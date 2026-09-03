-- bkz. PROGRESS madde 134 FAZ C ([TC-EKRAN-*] performans) - eksik DB index'leri. PostgreSQL
-- yabancı anahtarları OTOMATİK indekslemez; en sık join/filter edilen sütunlar aşağıda.
-- (CREATE INDEX CONCURRENTLY Flyway tx'i içinde çalışamaz; tablolar tek-şirket ölçeğinde küçük.)

-- ═══ 1. YEVMİYE (mizan / gelir tablosu / bilanço aggregasyonlarının kalbi) ═══
-- journal_entry_lines'ta journal_entry_id FK'i indekssizdi → her entry.getLines() ve tüm
-- netBalancesAsOf / periodTotalsByPrefix / trial-balance sorguları seq scan yapıyordu.
CREATE INDEX IF NOT EXISTS ix_jel_journal_entry ON journal_entry_lines (journal_entry_id);
CREATE INDEX IF NOT EXISTS ix_jel_account_code  ON journal_entry_lines (account_code);
CREATE INDEX IF NOT EXISTS ix_jel_party         ON journal_entry_lines (party_type, party_id) WHERE party_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_journal_entries_source
    ON journal_entries (company_id, source_event, source_document_id);
CREATE INDEX IF NOT EXISTS ix_journal_entries_date
    ON journal_entries (company_id, entry_date) WHERE is_deleted = false;

-- ═══ 2. BELGE KALEMLERİ (parent FK + product_id: izlenebilirlik, maliyet, rapor) ═══
CREATE INDEX IF NOT EXISTS ix_invoice_items_invoice   ON invoice_items (invoice_id);
CREATE INDEX IF NOT EXISTS ix_invoice_items_product   ON invoice_items (product_id);
CREATE INDEX IF NOT EXISTS ix_invoice_items_lot       ON invoice_items (product_id, lot_no) WHERE lot_no IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_pi_items_invoice        ON purchase_invoice_items (purchase_invoice_id);
CREATE INDEX IF NOT EXISTS ix_pi_items_product        ON purchase_invoice_items (product_id);
CREATE INDEX IF NOT EXISTS ix_pi_items_lot            ON purchase_invoice_items (product_id, lot_no) WHERE lot_no IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_dn_items_note           ON delivery_note_items (delivery_note_id);
CREATE INDEX IF NOT EXISTS ix_dn_items_product        ON delivery_note_items (product_id);
CREATE INDEX IF NOT EXISTS ix_dn_items_lot            ON delivery_note_items (product_id, lot_no) WHERE lot_no IS NOT NULL;

-- ═══ 3. STOK HAREKETLERİ (maliyet motoru + hareket raporları) ═══
CREATE INDEX IF NOT EXISTS ix_stock_movements_product
    ON stock_movements (company_id, product_id, movement_date);
CREATE INDEX IF NOT EXISTS ix_stock_movements_source
    ON stock_movements (company_id, source_document_id) WHERE source_document_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_stock_movements_warehouse
    ON stock_movements (company_id, warehouse_id, movement_date) WHERE warehouse_id IS NOT NULL;

-- ═══ 4. ÇEK/SENET + YEMEK ÇEKİ (FAZ C yeni sorguları) ═══
CREATE INDEX IF NOT EXISTS ix_checks_notes_status ON checks_notes (company_id, status) WHERE is_deleted = false;
CREATE INDEX IF NOT EXISTS ix_checks_notes_party  ON checks_notes (company_id, party_type, party_id) WHERE is_deleted = false;
CREATE INDEX IF NOT EXISTS ix_pos_receipt_payments_meal
    ON pos_receipt_payments (company_id, meal_ticket_provider_id, settlement_id)
    WHERE method = 'YEMEK_CEKI';
