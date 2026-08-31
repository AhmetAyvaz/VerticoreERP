-- bkz. PROGRESS madde 115 QA bulgusu (FINDING-26): "Dinamik KDV Alt-Hesap Yönlendirmesi".
--
-- Sorun (kullanıcı geri bildirimi): KDV oranına göre alt-hesap kırılımı KODA gömülüydü
-- (VatRateAccountRouter, "600.01" kodunu görünce sessizce 600.20'ye çeviriyordu) ama Yevmiye
-- Otomasyonu ekranında kural HÂLÂ "600.01" gösteriyordu → tutarsız, takip edilemez.
--
-- Çözüm: kural satırlarının hesap kodu, açık bir SİSTEM DEĞİŞKENİ token'ına çevrilir:
--   {VAT_SUBACCOUNT_600} = "600 tabanının KDV oranına göre alt hesabı"
-- Router SADECE bu token'ı görünce böler; Yevmiye Otomasyonu ekranı token'ı "Sistem
-- Değişkenleri" grubunda okunur bir etiketle gösterir. Kırılım yoksa güvenli fallback
-- taban + ".01" (yani eski davranışla tam uyumlu).
--
-- Rate-routed edilen satırlar (bkz. V73 ile eklenen 600.00/.10/.20, 391.xx, 153.xx, 191.xx,
-- 610.xx alt hesapları): matrah (NET_TOTAL), hesaplanan/indirilecek KDV (VAT_TOTAL) ve satış
-- iadesinde stoğa dönen malın maliyeti (COST_TOTAL, 153). 120/320/{DEFAULT_CASH_ACCOUNT}/621
-- (STMM) DOKUNULMAZ.

UPDATE posting_rule_lines SET account_code = '{VAT_SUBACCOUNT_600}'
 WHERE account_code = '600.01'
   AND posting_rule_id IN (SELECT id FROM posting_rules
       WHERE event_type IN ('SALES_INVOICE_APPROVED','SALES_INVOICE_CANCELLED'));

UPDATE posting_rule_lines SET account_code = '{VAT_SUBACCOUNT_391}'
 WHERE account_code = '391.01'
   AND posting_rule_id IN (SELECT id FROM posting_rules
       WHERE event_type IN ('SALES_INVOICE_APPROVED','SALES_INVOICE_CANCELLED','SALES_RETURN_APPROVED'));

UPDATE posting_rule_lines SET account_code = '{VAT_SUBACCOUNT_610}'
 WHERE account_code = '610.01'
   AND posting_rule_id IN (SELECT id FROM posting_rules WHERE event_type = 'SALES_RETURN_APPROVED');

UPDATE posting_rule_lines SET account_code = '{VAT_SUBACCOUNT_153}'
 WHERE account_code = '153.01'
   AND amount_basis IN ('NET_TOTAL','COST_TOTAL')
   AND posting_rule_id IN (SELECT id FROM posting_rules
       WHERE event_type IN ('PURCHASE_INVOICE_APPROVED','PURCHASE_INVOICE_CANCELLED',
                            'PURCHASE_RETURN_APPROVED','SALES_RETURN_APPROVED'));

UPDATE posting_rule_lines SET account_code = '{VAT_SUBACCOUNT_191}'
 WHERE account_code = '191.01'
   AND posting_rule_id IN (SELECT id FROM posting_rules
       WHERE event_type IN ('PURCHASE_INVOICE_APPROVED','PURCHASE_INVOICE_CANCELLED','PURCHASE_RETURN_APPROVED'));
