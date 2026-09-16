-- bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi. V191'in AYNI deseni: bugün
-- SPECIAL_TAX_POSTED/SPECIAL_TAX_CANCELLED'ın posting_rule_lines satırında '360.05' hâlâ LİTERAL
-- yazılı - bu yüzden bir Özel Vergi Tanımı'na özel hesap tanımlansa bile ÖTV hep 360.05'e
-- düşüyordu. 360.06 (Konaklama Vergisi) - sabit ulusal %2, tanım tablosuna bağlı değil - BİLEREK
-- DOKUNULMUYOR.

UPDATE posting_rule_lines SET account_code = '{SPECIAL_TAX_SUBACCOUNT_360}'
 WHERE account_code = '360.05'
   AND posting_rule_id IN (
       SELECT id FROM posting_rules WHERE event_type IN ('SPECIAL_TAX_POSTED', 'SPECIAL_TAX_CANCELLED'));
