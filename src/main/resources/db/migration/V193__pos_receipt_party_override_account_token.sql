-- bkz. "Hesap Eşleştirme Kuralları" Faz 3 (PARTY_ACCOUNT düzeltmesi) - V191'in AYNI deseni,
-- yalnızca POS_RECEIPT_POSTED için. Bu event V191'de atlanmıştı: posting_rule_lines'daki
-- CREDIT satırı '120.01' hâlâ LİTERAL yazılıydı (token DEĞİL), bu yüzden o cariye özel bir
-- hesap eşleştirmesi tanımlansa bile POS tahsilatı hep 120.01'e düşüyordu. POS her zaman
-- CUSTOMER tarafı olduğundan yalnızca {PARTY_OVERRIDE_ACCOUNT_120} yeterli. DEBIT satırındaki
-- {PARTY_ACCOUNT} - POS bileşen/kasa hesabı için FARKLI, doğru bir kullanım - DOKUNULMUYOR.

UPDATE posting_rule_lines SET account_code = '{PARTY_OVERRIDE_ACCOUNT_120}'
 WHERE account_code = '120.01'
   AND posting_rule_id IN (SELECT id FROM posting_rules WHERE event_type = 'POS_RECEIPT_POSTED');
