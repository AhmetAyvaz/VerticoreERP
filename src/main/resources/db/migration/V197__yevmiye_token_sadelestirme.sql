-- bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" (PROGRESS madde 230, test.md madde 10/10.1).
-- Kullanıcı, Otomatik Yevmiye Kuralları ekranında {PARTY_ACCOUNT}/{VAT_SUBACCOUNT_153} gibi
-- {} kodlarını GÖRDÜĞÜNDE bunun bir muhasebeci için anlamsız olduğunu belirtti. Üç kategoriye
-- göre sadeleştirme: (B) hiç değişmeyen sabitler token'dan çıkarılıp gerçek hesaba çevrilir,
-- (C/D) az seçenekli, kanal/ödeme aracı bazlı olanlar KOŞULLU AYRI kurallara bölünür (kural
-- motorunun zaten var olan condition mekanizması ilk kez bu iş için kullanılmış olur).

-- ============================================================================================
-- BÖLÜM B.1 — Banka Masrafı Gider Hesabı: hiç değişmeyen tek sabit, token'a hiç gerek yok.
-- ============================================================================================
UPDATE posting_rule_lines SET account_code = '770.03'
 WHERE account_code = '{BANK_FEE_EXPENSE_ACCOUNT}';

-- ============================================================================================
-- BÖLÜM C — {DEFAULT_CASH_ACCOUNT}: satış kanalına göre KOŞULLU 3 ayrı kurala bölünür
-- (Standart/Sıcak Satış/POS). POS_DAY_END_SERVICE (Gün Sonu Z-Raporu konsolidasyonu) GERÇEKTEN
-- `source='POS'` ile bir Invoice yaratıyor (bkz. PosDayEndService.java:102, `dto.setSource
-- ("POS")` - ilk migration denemesinde tam suit koşusunda Madde136PosDayEndTest'in kırılmasıyla
-- YAKALANDI, ilk taslaktaki "hiçbir kod yolu POS atamıyor" varsayımı YANLIŞTI çünkü grep yalnızca
-- `DocumentSource.POS` enum referansını arıyordu, string literal ("POS") DTO ataması KAÇTI).
-- ============================================================================================
DO $$
DECLARE
    r RECORD;
    new_rule_id BIGINT;
    variant RECORD;
    resolved_account TEXT;
BEGIN
    FOR r IN
        SELECT DISTINCT pr.id, pr.company_id, pr.event_type, pr.name, pr.condition_json, pr.priority
          FROM posting_rules pr
          JOIN posting_rule_lines prl ON prl.posting_rule_id = pr.id
         WHERE prl.account_code = '{DEFAULT_CASH_ACCOUNT}'
    LOOP
        FOR variant IN
            SELECT * FROM (VALUES
                ('STANDARD', 'Standart', 'SALES_INV_DEFAULT_CASH_ACCOUNT_ID', '100.01'),
                ('VAN_SALES', 'Sıcak Satış', 'SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID', '100.01'),
                ('POS', 'POS', 'POS_DEFAULT_CASH_ACCOUNT_ID', '100.01')
            ) AS t(source_value, label, param_key, fallback_account)
        LOOP
            SELECT cba.account_code INTO resolved_account
              FROM system_parameters sp JOIN cash_bank_accounts cba ON cba.id = sp.param_value::bigint
             WHERE sp.company_id = r.company_id AND sp.param_key = variant.param_key;
            IF resolved_account IS NULL THEN
                resolved_account := variant.fallback_account;
            END IF;

            INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
            VALUES (
                r.company_id, r.event_type,
                jsonb_set(
                    r.condition_json, '{all}',
                    (r.condition_json -> 'all')
                        || jsonb_build_array(jsonb_build_object('field', 'source', 'operator', 'EQUALS', 'value', variant.source_value))
                ),
                r.priority, true, r.name || ' (' || variant.label || ')'
            )
            RETURNING id INTO new_rule_id;

            INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
            SELECT new_rule_id,
                   CASE WHEN account_code = '{DEFAULT_CASH_ACCOUNT}' THEN resolved_account ELSE account_code END,
                   side, amount_basis, line_order
              FROM posting_rule_lines
             WHERE posting_rule_id = r.id;
        END LOOP;

        DELETE FROM posting_rule_lines WHERE posting_rule_id = r.id;
        DELETE FROM posting_rules WHERE id = r.id;
    END LOOP;
END $$;

-- ============================================================================================
-- BÖLÜM D — POS_RECEIPT_POSTED'ın tek, koşulsuz kuralı ("POS Kasa Fişi Tahsilatı (bileşen)"),
-- DEBIT satırındaki YANILTICI {PARTY_ACCOUNT} (cari DEĞİL, ödeme aracının kasa hesabı) yerine,
-- ödeme aracına (pos_leg_method) göre KOŞULLU 5 ayrı kurala bölünür. CREDIT satırı
-- ({PARTY_OVERRIDE_ACCOUNT_120} - GERÇEK cari eşleştirmesi) her varyantta AYNEN kalır.
-- ============================================================================================
DO $$
DECLARE
    r RECORD;
    new_rule_id BIGINT;
    resolved_account TEXT;
    method TEXT;
    label TEXT;
    fallback_account TEXT;
    legs TEXT[][] := ARRAY[
        ARRAY['NAKIT', 'Nakit', '100.01'],
        ARRAY['KREDI_KARTI', 'Kredi Kartı', '108.01'],
        ARRAY['YEMEK_CEKI', 'Yemek Çeki', '108.02'],
        ARRAY['HEDIYE_CEKI', 'Hediye Çeki', '108.03'],
        ARRAY['HAVALE', 'Havale', '102.01']
    ];
    i INT;
BEGIN
    FOR r IN
        SELECT DISTINCT pr.id, pr.company_id, pr.priority, pr.name
          FROM posting_rules pr
          JOIN posting_rule_lines prl ON prl.posting_rule_id = pr.id
         WHERE pr.event_type = 'POS_RECEIPT_POSTED' AND prl.account_code = '{PARTY_ACCOUNT}'
    LOOP
        FOR i IN 1 .. array_length(legs, 1) LOOP
            method := legs[i][1];
            label := legs[i][2];
            fallback_account := legs[i][3];

            SELECT sp.param_value INTO resolved_account
              FROM system_parameters sp
             WHERE sp.company_id = r.company_id AND sp.param_key = 'POS_ACCT_' || method;
            IF resolved_account IS NULL THEN
                resolved_account := fallback_account;
            END IF;

            INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
            VALUES (
                r.company_id, 'POS_RECEIPT_POSTED',
                jsonb_build_object('field', 'pos_leg_method', 'operator', 'EQUALS', 'value', method),
                r.priority, true, r.name || ' (' || label || ')'
            )
            RETURNING id INTO new_rule_id;

            INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
            SELECT new_rule_id,
                   CASE WHEN account_code = '{PARTY_ACCOUNT}' THEN resolved_account ELSE account_code END,
                   side, amount_basis, line_order
              FROM posting_rule_lines
             WHERE posting_rule_id = r.id;
        END LOOP;

        DELETE FROM posting_rule_lines WHERE posting_rule_id = r.id;
        DELETE FROM posting_rules WHERE id = r.id;
    END LOOP;
END $$;

-- POS_ACCT_* artık hiçbir kod tarafından okunmuyor (bkz. PosReceiptService.java değişikliği) -
-- yukarıdaki blok değerlerini zaten OKUDU, artık DB'de yetim kalan satırlar temizlenir.
DELETE FROM system_parameters WHERE param_key LIKE 'POS_ACCT_%';
