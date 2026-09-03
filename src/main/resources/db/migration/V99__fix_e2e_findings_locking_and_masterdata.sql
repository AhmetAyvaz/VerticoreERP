-- =====================================================================
-- PROGRESS madde 130 - E2E / yıkıcı test bulgularının düzeltmesi (test.md).
--
-- İçerik:
--   * BUG-C-002 / BUG-C-003: sipariş dışındaki belgelere de optimistic
--     locking (`version BIGINT NOT NULL DEFAULT 0`): invoices, purchase_invoices,
--     sales_offers, purchase_offers, delivery_notes, customers, suppliers,
--     cash_bank_accounts, payments.
--   * BUG-L-002: master_data_items katalog kirliliği temizliği (import'ta
--     üretilmiş XXX-NNN kodlu çöp/duplike satırlar).
--
-- Geri alınabilirlik: kolonlar `IF NOT EXISTS`, parametreler `WHERE NOT EXISTS`
-- ile idempotent. Master-data DELETE'i yalnızca `XXX-NNN` desenli, kanonik
-- karşılığı olan satırları hedefler; referanslı HR değerleri korunur.
-- Geri alma: `ALTER TABLE ... DROP COLUMN version` + parametre DELETE.
-- =====================================================================

-- ---------------------------------------------------------------------
-- BUG-C-002 / BUG-C-003: Optimistic locking (@Version).
-- Mevcut satırlar 0 alır; Hibernate her UPDATE'te +1 arttırır, eşzamanlı
-- ikinci commit ObjectOptimisticLockingFailureException → 409 OPTIMISTIC_LOCK
-- (bkz. GlobalExceptionHandler, madde 129).
-- ---------------------------------------------------------------------
ALTER TABLE invoices            ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE purchase_invoices   ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE sales_offers        ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE purchase_offers     ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE delivery_notes      ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE customers           ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE suppliers           ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE cash_bank_accounts  ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE payments            ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- ---------------------------------------------------------------------
-- OBS-C-007: Müşteri risk projeksiyonu artık cari bakiyeye yansımamış
-- taahhütleri de içerir (onaylı-fakat-GİB-beklenen faturalar DAİMA). Açık
-- siparişlerin de eklenmesi opsiyonel (siparişten üretilen faturayla çift
-- sayım riski nedeniyle varsayılan kapalı).
-- ---------------------------------------------------------------------
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'SALES_RISK_INCLUDE_OPEN_ORDERS', 'BOOLEAN', 'false',
       'Müşteri risk limiti kontrolünde açık (onaylı, karşılanmamış) siparişlerin tutarı da projeksiyona eklensin mi? (OBS-C-007). Siparişten üretilen faturayla çift sayımı önlemek için varsayılan kapalı.',
       true, 'Risk Kontrolüne Açık Siparişleri Dahil Et', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'SALES_RISK_INCLUDE_OPEN_ORDERS'
);

-- NOT (OBS-C-008): Tedarikçi risk limiti (Supplier.creditLimit) test.md'de "dekoratif"
-- diye işaretlenmişti; alan aslında V56 ile ZATEN kaldırılmış (DB/backend/frontend'de yok).
-- Ek düzeltme gerekmiyor - gözlem güncel değil.

-- ---------------------------------------------------------------------
-- BUG-L-002: master_data_items katalog kirliliği.
-- Excel/Şirket Kurulum import'unun test verisiyle defalarca çalıştırılması
-- her kategoride `XXX-NNN` kodlu 50+ çöp/duplike satır üretmiş. Bu satırların
-- kanonik karşılıkları (anlamlı kodlu: SATIS, NAKIT, EARSIV, 0/1/10/20 ...)
-- zaten mevcut. Referans bütünlüğü: master_data_items'a FK yok; değerler
-- string olarak tutulur. Fatura kategorileri (invoices) çöp kodları
-- KULLANMIYOR (doğrulandı) → koşulsuz silinir. HR kategorilerinde bir
-- çalışana/izne atanmış değer varsa o satır KORUNUR.
-- ---------------------------------------------------------------------

-- Fatura / vergi / ödeme kategorileri: koşulsuz (invoices/purchase_invoices referans vermiyor).
DELETE FROM master_data_items m
WHERE m.category IN ('VAT_RATE','INVOICE_TYPE','INVOICE_PROFILE','PAYMENT_TYPE','TAX_OFFICE')
  AND m.code ~ '^(KDV|SEN|FT|OD|VD)-[0-9]+$';

-- HR kategorileri: çalışana/izne atanmamış çöp satırları sil.
DELETE FROM master_data_items m
WHERE m.category = 'HR_DEPARTMENT'
  AND m.code ~ '^DEP-[0-9]+$'
  AND NOT EXISTS (SELECT 1 FROM employees e WHERE e.company_id = m.company_id AND e.department = m.name);

DELETE FROM master_data_items m
WHERE m.category = 'HR_JOB_TITLE'
  AND m.code ~ '^UNV-[0-9]+$'
  AND NOT EXISTS (SELECT 1 FROM employees e WHERE e.company_id = m.company_id AND e.job_title = m.name);

DELETE FROM master_data_items m
WHERE m.category = 'HR_EMPLOYMENT_TYPE'
  AND m.code ~ '^CT-[0-9]+$'
  AND NOT EXISTS (SELECT 1 FROM employees e WHERE e.company_id = m.company_id AND e.employment_type = m.name);

DELETE FROM master_data_items m
WHERE m.category = 'HR_LEAVE_TYPE'
  AND m.code ~ '^IZN-[0-9]+$'
  AND NOT EXISTS (SELECT 1 FROM leave_requests lr WHERE lr.leave_type = m.name);

-- Kalan tam-duplike satırlar (aynı company_id + category + name): en küçük id'yi tut.
-- Yalnızca kirlenmiş kategoriler + CURRENCY; party_groups kendi tablosunda (FK riski yok).
DELETE FROM master_data_items m
USING master_data_items keep
WHERE m.company_id = keep.company_id
  AND m.category = keep.category
  AND m.name = keep.name
  AND m.id > keep.id
  AND m.category IN ('VAT_RATE','INVOICE_TYPE','INVOICE_PROFILE','PAYMENT_TYPE','TAX_OFFICE',
                     'HR_DEPARTMENT','HR_JOB_TITLE','HR_EMPLOYMENT_TYPE','HR_LEAVE_TYPE','CURRENCY');
