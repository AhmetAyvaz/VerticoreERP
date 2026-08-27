-- bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN) VE YEVMİYE OTOMASYONU ENTEGRASYONU" master promptu
-- (AUDIT_REPORT.md bulgu 2.3'ün kullanıcı tarafından verilen tam çözümü).

CREATE TABLE internal_transfers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    transfer_number VARCHAR(50) NOT NULL,
    transfer_date DATE NOT NULL,
    source_account_id BIGINT NOT NULL REFERENCES cash_bank_accounts(id),
    target_account_id BIGINT NOT NULL REFERENCES cash_bank_accounts(id),
    amount NUMERIC(18,2) NOT NULL,
    description TEXT,
    -- bkz. GÖREV bölüm 3 "İptal Mantığı" - COMPLETED: oluşturulduğu an işlenir (bu ekranda
    -- ayrı bir onay adımı yok). CANCELLED: iptal edilmiş, her iki hesabın bakiyesi ve
    -- Yevmiye Fişi ters kayıtla geri alınmış.
    status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED',
    journal_entry_id BIGINT REFERENCES journal_entries(id),
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX ux_internal_transfers_number ON internal_transfers (company_id, transfer_number);
CREATE INDEX idx_internal_transfers_company ON internal_transfers (company_id);

-- bkz. GÖREV bölüm 1 - "FIN_ENABLE_INTERNAL_TRANSFER".
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
VALUES (1, 'FINANCE', 'FIN_ENABLE_INTERNAL_TRANSFER', 'BOOLEAN', 'true',
        'Kasa/Banka İç Transfer (Virman) modülü Tahsilat/Ödeme Girişi ekranında bir seçenek olarak sunulsun mu?',
        true, 'Kasa/Banka İç Transfer (Virman) Aktif mi?', '', '');

-- bkz. GÖREV bölüm 4 - "Yevmiye Otomasyonu Entegrasyonu (KODA GÖMÜLMEDEN)". amount_basis
-- GRAND_TOTAL olarak kullanılır (PostingContext.grandTotal = transfer tutarı) - hesap
-- kodları {SOURCE_ACCOUNT}/{TARGET_ACCOUNT} token'larıyla İŞLEM ANINDA, kullanıcının SEÇTİĞİ
-- gerçek hesaplara çözümlenir (bkz. SourceAccountTokenStrategy/TargetAccountTokenStrategy).
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'INTERNAL_TRANSFER_POSTED', NULL, 10, true, 'Kasa/Banka İç Transfer (Virman)');

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '{TARGET_ACCOUNT}', 'DEBIT', 'GRAND_TOTAL', 1 FROM posting_rules WHERE company_id = 1 AND event_type = 'INTERNAL_TRANSFER_POSTED'
UNION ALL
SELECT id, '{SOURCE_ACCOUNT}', 'CREDIT', 'GRAND_TOTAL', 2 FROM posting_rules WHERE company_id = 1 AND event_type = 'INTERNAL_TRANSFER_POSTED';
