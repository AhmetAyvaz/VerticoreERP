-- =====================================================================
-- PROGRESS madde 114 - "MASTER PROMPT: SYSTEM REFACTORING & CARİ BAKİYE
-- MAHSUP ENTEGRASYONU"
--
-- 1) payments.payment_number  -> Numaratör Yönetimi'nden dinamik fiş no
--    (TAH-{YYYY}-000001); eski kayıtlar NULL kalır, liste onları #<id> ile gösterir.
-- 2) payments.is_balance_offset -> "Cari Bakiyeden Fatura Kapama (Mahsup)" ile
--    üretilen, nakit akışı OLMAYAN Payment kaydını işaretler.
-- 3) journal_entries.voucher_type -> VUK 225 fiş tipi (ACILIS/TAHSIL/TEDIYE/
--    MAHSUP/KAPANIS). entry_type'a DOKUNULMAZ (mevcut OTOMATIK guard'ları korunur);
--    voucher_type ayrı bir kolon olarak "Fiş Tipi" sütununu besler.
-- 4) PAYMENT numaratörü + FINANCE_PAYMENT_POSTED / CUSTOMER_BALANCE_OFFSET
--    posting_rules seed'i (kural motoru "tam rip-out" - Tahsilat/Ödeme fişleri
--    artık koda gömülü değil, bu kurallardan türetilir).
-- 5) ACCT_CASH_TEVSIK_LIMIT sistem parametresi (nakit tevsik sınırı, VUK).
-- =====================================================================

-- ------------------------------------------------------------------
-- 0. posting_rule_lines.amount_basis genişletme - yeni tutar bazları
--    (COMMISSION_VAT_AMOUNT = 21 karakter) eski VARCHAR(20) sınırını aşıyor.
-- ------------------------------------------------------------------
ALTER TABLE posting_rule_lines ALTER COLUMN amount_basis TYPE VARCHAR(30);

-- ------------------------------------------------------------------
-- 1-2. payments kolonları
-- ------------------------------------------------------------------
ALTER TABLE payments ADD COLUMN payment_number VARCHAR(50);
ALTER TABLE payments ADD COLUMN is_balance_offset BOOLEAN NOT NULL DEFAULT false;

-- ------------------------------------------------------------------
-- 3. journal_entries.voucher_type + geçmişe reclassify
-- ------------------------------------------------------------------
ALTER TABLE journal_entries ADD COLUMN voucher_type VARCHAR(20);

-- Manuel fişlerde entry_type zaten VUK fiş tipidir - doğrudan taşı.
UPDATE journal_entries
   SET voucher_type = entry_type
 WHERE entry_type IN ('ACILIS', 'TAHSIL', 'TEDIYE', 'MAHSUP', 'KAPANIS');

-- Otomatik (entry_type='OTOMATIK') fişler: bağlı satırlarda 100* (KASA) hesabı
-- BORÇ ise Tahsil, ALACAK ise Tediye, hiç yoksa Mahsup.
UPDATE journal_entries je
   SET voucher_type = 'TAHSIL'
 WHERE je.voucher_type IS NULL
   AND EXISTS (SELECT 1 FROM journal_entry_lines l
                WHERE l.journal_entry_id = je.id
                  AND l.account_code LIKE '100%'
                  AND COALESCE(l.debit, 0) > 0);

UPDATE journal_entries je
   SET voucher_type = 'TEDIYE'
 WHERE je.voucher_type IS NULL
   AND EXISTS (SELECT 1 FROM journal_entry_lines l
                WHERE l.journal_entry_id = je.id
                  AND l.account_code LIKE '100%'
                  AND COALESCE(l.credit, 0) > 0);

UPDATE journal_entries SET voucher_type = 'MAHSUP' WHERE voucher_type IS NULL;

-- ------------------------------------------------------------------
-- 4a. PAYMENT numaratörü (company 1) - kullanıcı UI'dan eklemiş olabilir; yoksa ekle.
-- ------------------------------------------------------------------
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'PAYMENT', 'Tahsilat / Ödeme Fişi', 'TAH-{YYYY}-', '', 6, 0, true, false
 WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'PAYMENT');

-- ------------------------------------------------------------------
-- 4b. FINANCE_PAYMENT_POSTED posting_rules (kural motoru "tam rip-out")
--
-- Tutarlar PaymentController tarafından PostingContext.extraFields'a yazılır
-- (GROSS_AMOUNT / NET_CASH_AMOUNT / COMMISSION_AMOUNT / COMMISSION_VAT_AMOUNT /
--  BANK_FEE_AMOUNT / BANK_FEE_VAT_AMOUNT). Hesap kodları da extraFields'tan
-- token ile çözülür: {SELECTED_CASH_ACCOUNT} / {PARTY_ACCOUNT} /
-- {SELECTED_COMMISSION_EXPENSE_ACCOUNT} / {SELECTED_COMMISSION_VAT_ACCOUNT} /
-- {BANK_FEE_EXPENSE_ACCOUNT} / {BANK_FEE_VAT_ACCOUNT}.
-- Koşul alanları: payment_direction (TAHSILAT/ODEME), account_type (KASA/BANKA/POS),
-- has_bank_fee (true/false).
-- ------------------------------------------------------------------

-- (I) Düz Nakit/Havale TAHSİLAT (masrafsız, KASA/BANKA)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'FINANCE_PAYMENT_POSTED',
        '{"all":[{"field":"payment_direction","operator":"EQUALS","value":"TAHSILAT"},{"field":"has_bank_fee","operator":"EQUALS","value":"false"},{"field":"account_type","operator":"IN","value":["KASA","BANKA"]}]}',
        10, true, 'Nakit/Havale Tahsilat (Masrafsız)');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '{SELECTED_CASH_ACCOUNT}', 'DEBIT', 'NET_CASH_AMOUNT', 1 FROM posting_rules WHERE company_id = 1 AND name = 'Nakit/Havale Tahsilat (Masrafsız)'
UNION ALL
SELECT id, '{PARTY_ACCOUNT}', 'CREDIT', 'GROSS_AMOUNT', 2 FROM posting_rules WHERE company_id = 1 AND name = 'Nakit/Havale Tahsilat (Masrafsız)';

-- (II) Düz Nakit/Havale ÖDEME (masrafsız, KASA/BANKA)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'FINANCE_PAYMENT_POSTED',
        '{"all":[{"field":"payment_direction","operator":"EQUALS","value":"ODEME"},{"field":"has_bank_fee","operator":"EQUALS","value":"false"},{"field":"account_type","operator":"IN","value":["KASA","BANKA"]}]}',
        10, true, 'Nakit/Havale Ödeme (Masrafsız)');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '{PARTY_ACCOUNT}', 'DEBIT', 'GROSS_AMOUNT', 1 FROM posting_rules WHERE company_id = 1 AND name = 'Nakit/Havale Ödeme (Masrafsız)'
UNION ALL
SELECT id, '{SELECTED_CASH_ACCOUNT}', 'CREDIT', 'NET_CASH_AMOUNT', 2 FROM posting_rules WHERE company_id = 1 AND name = 'Nakit/Havale Ödeme (Masrafsız)';

-- (III) Komisyonlu POS TAHSİLAT (4 satır)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'FINANCE_PAYMENT_POSTED',
        '{"all":[{"field":"payment_direction","operator":"EQUALS","value":"TAHSILAT"},{"field":"account_type","operator":"EQUALS","value":"POS"}]}',
        5, true, 'Komisyonlu POS Tahsilat');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '{SELECTED_CASH_ACCOUNT}', 'DEBIT', 'NET_CASH_AMOUNT', 1 FROM posting_rules WHERE company_id = 1 AND name = 'Komisyonlu POS Tahsilat'
UNION ALL
SELECT id, '{SELECTED_COMMISSION_EXPENSE_ACCOUNT}', 'DEBIT', 'COMMISSION_AMOUNT', 2 FROM posting_rules WHERE company_id = 1 AND name = 'Komisyonlu POS Tahsilat'
UNION ALL
SELECT id, '{SELECTED_COMMISSION_VAT_ACCOUNT}', 'DEBIT', 'COMMISSION_VAT_AMOUNT', 3 FROM posting_rules WHERE company_id = 1 AND name = 'Komisyonlu POS Tahsilat'
UNION ALL
SELECT id, '{PARTY_ACCOUNT}', 'CREDIT', 'GROSS_AMOUNT', 4 FROM posting_rules WHERE company_id = 1 AND name = 'Komisyonlu POS Tahsilat';

-- (IV) Masraflı Banka Havale/EFT ÖDEME (4 satır)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'FINANCE_PAYMENT_POSTED',
        '{"all":[{"field":"payment_direction","operator":"EQUALS","value":"ODEME"},{"field":"has_bank_fee","operator":"EQUALS","value":"true"}]}',
        5, true, 'Masraflı Banka Havale Ödeme');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '{PARTY_ACCOUNT}', 'DEBIT', 'GROSS_AMOUNT', 1 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Ödeme'
UNION ALL
SELECT id, '{BANK_FEE_EXPENSE_ACCOUNT}', 'DEBIT', 'BANK_FEE_AMOUNT', 2 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Ödeme'
UNION ALL
SELECT id, '{BANK_FEE_VAT_ACCOUNT}', 'DEBIT', 'BANK_FEE_VAT_AMOUNT', 3 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Ödeme'
UNION ALL
SELECT id, '{SELECTED_CASH_ACCOUNT}', 'CREDIT', 'NET_CASH_AMOUNT', 4 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Ödeme';

-- (V) Masraflı Banka Havale/EFT TAHSİLAT (4 satır, simetrik)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'FINANCE_PAYMENT_POSTED',
        '{"all":[{"field":"payment_direction","operator":"EQUALS","value":"TAHSILAT"},{"field":"has_bank_fee","operator":"EQUALS","value":"true"}]}',
        5, true, 'Masraflı Banka Havale Tahsilat');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '{SELECTED_CASH_ACCOUNT}', 'DEBIT', 'NET_CASH_AMOUNT', 1 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Tahsilat'
UNION ALL
SELECT id, '{BANK_FEE_EXPENSE_ACCOUNT}', 'DEBIT', 'BANK_FEE_AMOUNT', 2 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Tahsilat'
UNION ALL
SELECT id, '{BANK_FEE_VAT_ACCOUNT}', 'DEBIT', 'BANK_FEE_VAT_AMOUNT', 3 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Tahsilat'
UNION ALL
SELECT id, '{PARTY_ACCOUNT}', 'CREDIT', 'GROSS_AMOUNT', 4 FROM posting_rules WHERE company_id = 1 AND name = 'Masraflı Banka Havale Tahsilat';

-- ------------------------------------------------------------------
-- 4c. CUSTOMER_BALANCE_OFFSET posting rule (Cari Bakiyeden Fatura Kapama / Mahsup)
--   {PARTY_ACCOUNT} BORÇ  OFFSET_AMOUNT  (eski avans/alacağı kapama)
--   {PARTY_ACCOUNT} ALACAK OFFSET_AMOUNT (yeni fatura borcunu kapama)
-- Nakit akışı YOK - 100/102 hesabı fişte yer almaz => voucher_type = MAHSUP.
-- ------------------------------------------------------------------
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'CUSTOMER_BALANCE_OFFSET', NULL, 10, true, 'Cari Bakiye Mahsup Fişi');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '{PARTY_ACCOUNT}', 'DEBIT', 'OFFSET_AMOUNT', 1 FROM posting_rules WHERE company_id = 1 AND name = 'Cari Bakiye Mahsup Fişi'
UNION ALL
SELECT id, '{PARTY_ACCOUNT}', 'CREDIT', 'OFFSET_AMOUNT', 2 FROM posting_rules WHERE company_id = 1 AND name = 'Cari Bakiye Mahsup Fişi';

-- ------------------------------------------------------------------
-- 5. Nakit tevsik sınırı (VUK) - Tahsil Fişi uyarısı için.
-- ------------------------------------------------------------------
INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description, is_active_logic)
SELECT 1, 'ACCT_CASH_TEVSIK_LIMIT', '7000', 'DECIMAL', 'ACCOUNTING',
       'Nakit tevsik (belgelendirme) zorunluluğu sınırı (TL) - bu tutarı aşan nakit tahsilatta Mahsup (Banka) fişi önerilir.', true
 WHERE NOT EXISTS (SELECT 1 FROM system_parameters WHERE company_id = 1 AND param_key = 'ACCT_CASH_TEVSIK_LIMIT');
