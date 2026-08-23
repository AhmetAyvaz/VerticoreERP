-- bkz. "SERP Finans, Kasa/Banka, POS ve Tahsilat/Odeme Modulu UI/UX, Business Logic ve
-- ACID Mimarisi Refactoring" master prompt. Idempotent (WHERE NOT EXISTS / IF NOT EXISTS)
-- - gercek gelistirme veritabanina da uygulanacagi icin (bkz. CLAUDE.md standing auto-deploy).

-- =====================================================================================
-- 1. cash_bank_accounts: POS karti alanlari + Banka'nin Sube No/Hesap No alanlari
-- =====================================================================================
ALTER TABLE cash_bank_accounts
    ADD COLUMN IF NOT EXISTS branch_no VARCHAR(20),
    ADD COLUMN IF NOT EXISTS account_no VARCHAR(30),
    ADD COLUMN IF NOT EXISTS linked_bank_account_id BIGINT REFERENCES cash_bank_accounts(id),
    ADD COLUMN IF NOT EXISTS commission_rate DECIMAL(7,4),
    ADD COLUMN IF NOT EXISTS commission_vat_rate DECIMAL(7,4) DEFAULT 20,
    ADD COLUMN IF NOT EXISTS valor_days INTEGER,
    ADD COLUMN IF NOT EXISTS commission_expense_account_code VARCHAR(20),
    ADD COLUMN IF NOT EXISTS commission_vat_account_code VARCHAR(20),
    ADD COLUMN IF NOT EXISTS is_deleted BOOLEAN NOT NULL DEFAULT FALSE;

-- =====================================================================================
-- 2. payments: idempotency, iptal/ters kayit, POS/banka masrafi kirilimi, fis izlenebilirligi
-- =====================================================================================
ALTER TABLE payments
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(100),
    ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, CANCELLED
    ADD COLUMN IF NOT EXISTS reversal_of_payment_id BIGINT REFERENCES payments(id),
    ADD COLUMN IF NOT EXISTS journal_entry_id BIGINT REFERENCES journal_entries(id),
    ADD COLUMN IF NOT EXISTS gross_amount DECIMAL(18,2),
    ADD COLUMN IF NOT EXISTS commission_amount DECIMAL(18,2),
    ADD COLUMN IF NOT EXISTS commission_vat_amount DECIMAL(18,2),
    ADD COLUMN IF NOT EXISTS bank_fee_amount DECIMAL(18,2),
    ADD COLUMN IF NOT EXISTS bank_fee_vat_amount DECIMAL(18,2),
    ADD COLUMN IF NOT EXISTS bank_fee_vat_rate DECIMAL(7,4),
    ADD COLUMN IF NOT EXISTS reference_no VARCHAR(50),
    ADD COLUMN IF NOT EXISTS counterparty_iban VARCHAR(34);

-- bkz. GOREV bolum 6 - "Idempotency-Key dogrulamasi zorunlu" (ayni sirket icinde
-- benzersiz olmali; NULL'lar - eski kayitlar/anahtar gonderilmeyen istekler - kisitin
-- disinda tutulur, bu yuzden partial UNIQUE index kullanilir).
CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_company_idempotency_key
    ON payments (company_id, idempotency_key) WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_payments_reversal_of ON payments (reversal_of_payment_id);

-- =====================================================================================
-- 3. checks_notes: idempotency + tahsilat sonrasi virman fisinin izlenebilirligi
-- =====================================================================================
ALTER TABLE checks_notes
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(100),
    ADD COLUMN IF NOT EXISTS journal_entry_id BIGINT REFERENCES journal_entries(id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_checks_notes_company_idempotency_key
    ON checks_notes (company_id, idempotency_key) WHERE idempotency_key IS NOT NULL;

-- =====================================================================================
-- 4. audit_logs: GOREV bolum 5 - "Negatif Kasa Bakiyesi Mutabakat Ihtiyaci" gibi kritik
-- onbellek/uyari kayitlarinin tutuldugu jenerik denetim gunlugu (bu projede henuz yoktu).
-- =====================================================================================
CREATE TABLE IF NOT EXISTS audit_logs (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    severity VARCHAR(20) NOT NULL, -- INFO, WARNING, CRITICAL
    event_type VARCHAR(50) NOT NULL,
    message TEXT NOT NULL,
    related_entity VARCHAR(50),
    related_id BIGINT,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_company_severity ON audit_logs (company_id, severity, created_at DESC);

-- =====================================================================================
-- 5b. field_definitions - 'finance.accounts.form' / 'account_type' dropdown_options'i
-- "KASA,BANKA" idi (POS henuz yokken seed edilmisti); GOREV bolum 1 icin POS eklenir,
-- aksi halde FieldDefinitionValidationService POS secimini "gecerli bir secenek degil"
-- diyerek REDDEDERDI (bkz. PROGRESS.md - izole ortamda bulunup duzeltilen gercek hata).
-- =====================================================================================
UPDATE field_definitions
SET dropdown_options = 'KASA,BANKA,POS'
WHERE screen_key = 'finance.accounts.form' AND field_key = 'account_type' AND dropdown_options = 'KASA,BANKA';

-- =====================================================================================
-- 5. Tekduzen Hesap Plani (TDHP) - bu modulun ihtiyac duydugu, henuz seed edilmemis
-- hesaplar (bkz. PHASE 2 standart 4 seviyeli hiyerarsi kurallari - GRUP/SINIF/ANA_HESAP/
-- ALT_HESAP, yalnizca ALT_HESAP postelenebilir).
-- =====================================================================================

-- 101 Alinan Cekler (10 HAZIR DEGERLER altinda, 100/102 ile kardes)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, financial_statement_class, is_selectable)
SELECT 1, '101', 'ALINAN CEKLER', '10', 'AKTIF', 'ANA_HESAP', 'DEBIT', 'DONEN_VARLIK', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '101');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, financial_statement_class, is_selectable)
SELECT 1, '101.01', 'PORTFOYDEKI CEKLER', '101', 'AKTIF', 'ALT_HESAP', 'DEBIT', 'DONEN_VARLIK', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '101.01');

-- 108 Diger Hazir Degerler (POS Alacaklari)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, financial_statement_class, is_selectable)
SELECT 1, '108', 'DIGER HAZIR DEGERLER', '10', 'AKTIF', 'ANA_HESAP', 'DEBIT', 'DONEN_VARLIK', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '108');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, financial_statement_class, is_selectable)
SELECT 1, '108.01', 'POS ALACAKLARI', '108', 'AKTIF', 'ALT_HESAP', 'DEBIT', 'DONEN_VARLIK', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '108.01');

-- 64 Diger Faaliyetlerden Olagan Gelir ve Karlar (6 GRUP altinda, 60/62 ile kardes) - 646 Kambiyo Karlari
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '64', 'DIGER FAALIYETLERDEN OLAGAN GELIR VE KARLAR', '6', 'GELIR', 'SINIF', 'CREDIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '64');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '646', 'KAMBIYO KARLARI', '64', 'GELIR', 'ANA_HESAP', 'CREDIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '646');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '646.01', 'KAMBIYO KARLARI', '646', 'GELIR', 'ALT_HESAP', 'CREDIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '646.01');

-- 65 Diger Faaliyetlerden Olagan Gider ve Zararlar - 653 Komisyon Giderleri, 656 Kambiyo Zararlari
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '65', 'DIGER FAALIYETLERDEN OLAGAN GIDER VE ZARARLAR (-)', '6', 'GIDER', 'SINIF', 'DEBIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '65');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '653', 'KOMISYON GIDERLERI', '65', 'GIDER', 'ANA_HESAP', 'DEBIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '653');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '653.01', 'POS/BANKA KOMISYON GIDERLERI', '653', 'GIDER', 'ALT_HESAP', 'DEBIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '653.01');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '656', 'KAMBIYO ZARARLARI', '65', 'GIDER', 'ANA_HESAP', 'DEBIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '656');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '656.01', 'KAMBIYO ZARARLARI', '656', 'GIDER', 'ALT_HESAP', 'DEBIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '656.01');

-- 67 Olagandisi Gelir ve Karlar - 679 Diger Olagandisi Gelir ve Karlar (kurus yuvarlama +)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '67', 'OLAGANDISI GELIR VE KARLAR', '6', 'GELIR', 'SINIF', 'CREDIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '67');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '679', 'DIGER OLAGANDISI GELIR VE KARLAR', '67', 'GELIR', 'ANA_HESAP', 'CREDIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '679');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '679.01', 'KURUS YUVARLAMA FARKLARI', '679', 'GELIR', 'ALT_HESAP', 'CREDIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '679.01');

-- 68 Olagandisi Gider ve Zararlar - 689 Diger Olagandisi Gider ve Zararlar (kurus yuvarlama -)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '68', 'OLAGANDISI GIDER VE ZARARLAR (-)', '6', 'GIDER', 'SINIF', 'DEBIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '68');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '689', 'DIGER OLAGANDISI GIDER VE ZARARLAR', '68', 'GIDER', 'ANA_HESAP', 'DEBIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '689');
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '689.01', 'KURUS YUVARLAMA FARKLARI', '689', 'GIDER', 'ALT_HESAP', 'DEBIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '689.01');

-- 770.03 Banka Islem Giderleri (mevcut 770 ANA_HESAP altina YENI bir ALT_HESAP - 770.01
-- "Personel Giderleri" ve 770.02 "Kira Giderleri" ile kardes; GOREV metninin ornek verdigi
-- "770.01.XXX" kodu burada KULLANILMADI, cunku 770.01 zaten Personel Giderleri'ne ait -
-- bkz. PROGRESS.md, ayni "spec ornegi somut veriyle catisiyorsa dogru/mevcut koda sadik
-- kalinir" karari onceki gorevlerde de (391/191 KDV yonu) uygulanmisti).
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '770.03', 'BANKA ISLEM GIDERLERI', '770', 'GIDER', 'ALT_HESAP', 'DEBIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '770.03');
