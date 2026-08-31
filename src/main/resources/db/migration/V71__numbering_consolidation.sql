-- =====================================================================
-- PROGRESS madde 115 - "KONTROL PANELİ, NUMARATÖR, DENETİM İZİ, UI KAYMALARI
-- VE FULL RBAC REFACTORING" - Alan 1 + 2: Numaratör Konsolidasyonu (Single
-- Source of Truth).
--
-- Fatura / İrsaliye / Yevmiye / Cari-kod üretimi artık tek kaynak olarak
-- Numaratör Yönetimi (numerators tablosu + NumeratorService.incrementAndGet
-- ATOMİK sayacı) üzerinden çalışır. Kontrol Paneli'ndeki *_NUMBERING_FORMAT /
-- *_AUTO_CODE_FORMAT parametreleri kaldırılır.
--
-- Yan fayda: SalesInvoice/PurchaseInvoice/DeliveryNote numaralandırması şu ana
-- kadar `repository.count() + 1` ile üretiliyordu (klasik yarış durumu -
-- codebase'in "Faz 2" olarak ertelediği bilinen hata, bkz. DocumentSequenceService
-- javadoc); atomik numeratör sayacına geçiş bu hatayı da kapatır.
-- =====================================================================

-- ------------------------------------------------------------------
-- 1. numerators.current_counter'ı mevcut belgelerin EN BÜYÜK numarik ekiyle
--    eşitle (kesintisiz devam - V23 deseni). Bu satırlar V23/V31'de zaten
--    "tanımlanabilir ama akışa bağlı değil" olarak seed edilmişti.
-- ------------------------------------------------------------------

-- Satış Faturası (FAT-YYYY-NNNNNN)
UPDATE numerators SET current_counter = COALESCE((
        SELECT MAX(CAST(substring(invoice_number FROM '[0-9]+$') AS integer))
        FROM invoices WHERE company_id = 1 AND invoice_number ~ '^FAT-'
    ), 0), updated_at = now()
 WHERE company_id = 1 AND object_type = 'SALES_INVOICE';

-- Satın Alma Faturası - mevcut kayıtlar ALS-YYYY-NNNNNN (hardcoded "ALS" öneki);
-- numeratör önekini de bu mevcut seriyle hizala (AFAT- -> ALS-).
UPDATE numerators SET prefix = 'ALS-{YYYY}', current_counter = COALESCE((
        SELECT MAX(CAST(substring(invoice_number FROM '[0-9]+$') AS integer))
        FROM purchase_invoices WHERE company_id = 1 AND invoice_number ~ '^ALS-'
    ), 0), updated_at = now()
 WHERE company_id = 1 AND object_type = 'PURCHASE_INVOICE';

-- Satış İrsaliyesi (IRS-YYYY-NNNNNN)
UPDATE numerators SET current_counter = COALESCE((
        SELECT MAX(CAST(substring(delivery_note_number FROM '[0-9]+$') AS integer))
        FROM delivery_notes WHERE company_id = 1 AND direction = 'SALES' AND delivery_note_number ~ '^IRS-'
    ), 0), updated_at = now()
 WHERE company_id = 1 AND object_type = 'SALES_DELIVERY_NOTE';

-- Satın Alma İrsaliyesi (GIRS-YYYY-NNNNNN)
UPDATE numerators SET current_counter = COALESCE((
        SELECT MAX(CAST(substring(delivery_note_number FROM '[0-9]+$') AS integer))
        FROM delivery_notes WHERE company_id = 1 AND direction = 'PURCHASE' AND delivery_note_number ~ '^GIRS-'
    ), 0), updated_at = now()
 WHERE company_id = 1 AND object_type = 'PURCHASE_DELIVERY_NOTE';

-- Yevmiye Fişi (YEV-YYYY-NNNNNN) - storno/ters kayıtlar da numara tükettiğinden
-- count() DEĞİL, gerçek MAX ek kullanılır.
UPDATE numerators SET current_counter = COALESCE((
        SELECT MAX(CAST(substring(entry_number FROM '[0-9]+$') AS integer))
        FROM journal_entries WHERE company_id = 1 AND entry_number ~ '^YEV-'
    ), 0), updated_at = now()
 WHERE company_id = 1 AND object_type = 'JOURNAL_ENTRY';

-- Müşteri Kodu (MUS-YYYY-NNNNNN)
UPDATE numerators SET current_counter = COALESCE((
        SELECT MAX(CAST(substring(customer_code FROM '[0-9]+$') AS integer))
        FROM customers WHERE company_id = 1 AND customer_code ~ '^MUS-'
    ), 0), updated_at = now()
 WHERE company_id = 1 AND object_type = 'CUSTOMER_CODE';

-- Tedarikçi Kodu (TED-YYYY-NNNNNN)
UPDATE numerators SET current_counter = COALESCE((
        SELECT MAX(CAST(substring(supplier_code FROM '[0-9]+$') AS integer))
        FROM suppliers WHERE company_id = 1 AND supplier_code ~ '^TED-'
    ), 0), updated_at = now()
 WHERE company_id = 1 AND object_type = 'SUPPLIER_CODE';

-- Diğer şirketler (varsa) için de satır garantisi - yoksa ekle (V23 deseni).
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT c.id, t.object_type, t.label, t.prefix, '-', 6, 0, false, false
FROM companies c
CROSS JOIN (VALUES
        ('SALES_INVOICE', 'Satış Faturası', 'FAT-{YYYY}'),
        ('PURCHASE_INVOICE', 'Satın Alma Faturası', 'ALS-{YYYY}'),
        ('SALES_DELIVERY_NOTE', 'Satış İrsaliyesi', 'IRS-{YYYY}'),
        ('PURCHASE_DELIVERY_NOTE', 'Satın Alma İrsaliyesi', 'GIRS-{YYYY}'),
        ('JOURNAL_ENTRY', 'Yevmiye Fişi', 'YEV-{YYYY}'),
        ('CUSTOMER_CODE', 'Müşteri Kodu', 'MUS-{YYYY}'),
        ('SUPPLIER_CODE', 'Tedarikçi Kodu', 'TED-{YYYY}')
    ) AS t(object_type, label, prefix)
WHERE NOT EXISTS (
    SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = t.object_type
);

-- ------------------------------------------------------------------
-- 2. Kontrol Paneli'nden belge numara/kod formatı parametrelerini kaldır
--    (Single Source of Truth: artık yalnızca Numaratör Yönetimi).
-- ------------------------------------------------------------------
-- (V55 metadata AYRI bir tablo değil - system_parameters'a eklenen kolonlar; tek DELETE yeterli.)
DELETE FROM system_parameters WHERE param_key IN (
    'SALES_INV_NUMBERING_FORMAT', 'SALES_DN_NUMBERING_FORMAT', 'PURCH_DN_NUMBERING_FORMAT',
    'ACCT_JOURNAL_NUMBERING_FORMAT', 'SALES_CUST_AUTO_CODE_FORMAT', 'PURCH_SUPP_AUTO_CODE_FORMAT'
);
