-- bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu).
--
-- V74'ün ({VAT_SUBACCOUNT_600} deseni) BİREBİR AYNI çözümü: kural satırlarının 120.01/320.01
-- literal hesap kodları, açık SİSTEM DEĞİŞKENİ token'larına çevrilir:
--   {PARTY_OVERRIDE_ACCOUNT_120} = "120.01 tabanının, cariye/cari grubuna göre özel hesabı"
--   {PARTY_OVERRIDE_ACCOUNT_320} = "320.01 tabanının, cariye/cari grubuna göre özel hesabı"
-- Hesap Eşleştirme Kuralları ekranında bir eşleştirme yoksa (ya da tanımlı ise ama hesap planında
-- bulunamıyorsa) güvenli fallback taban koddur (120.01/320.01) - eski davranışla TAM uyumlu.
--
-- {PARTY_ACCOUNT} (mevcut, farklı bir token - extraFields.party_account_code'dan sabit bir
-- Tahsilat/Ödeme/POS/FX değeri okur) BİLİNÇLİ OLARAK dokunulmadı/kullanılmadı - isim çakışması
-- yaratmamak için farklı bir token adı seçildi. POS_RECEIPT_POSTED (V108, zaten {PARTY_ACCOUNT}
-- kullanıyor) ve V137'nin FX yeniden değerleme parametreleri (system_parameters, bu tabloda
-- DEĞİL) aşağıdaki event_type filtresinin doğal bir sonucu olarak ETKİLENMİYOR.

UPDATE posting_rule_lines SET account_code = '{PARTY_OVERRIDE_ACCOUNT_120}'
 WHERE account_code = '120.01'
   AND posting_rule_id IN (SELECT id FROM posting_rules
       WHERE event_type IN ('SALES_INVOICE_APPROVED','SALES_INVOICE_CANCELLED',
                             'PURCHASE_INVOICE_APPROVED','PURCHASE_INVOICE_CANCELLED',
                             'SALES_RETURN_APPROVED','PURCHASE_RETURN_APPROVED'));

UPDATE posting_rule_lines SET account_code = '{PARTY_OVERRIDE_ACCOUNT_320}'
 WHERE account_code = '320.01'
   AND posting_rule_id IN (SELECT id FROM posting_rules
       WHERE event_type IN ('SALES_INVOICE_APPROVED','SALES_INVOICE_CANCELLED',
                             'PURCHASE_INVOICE_APPROVED','PURCHASE_INVOICE_CANCELLED',
                             'SALES_RETURN_APPROVED','PURCHASE_RETURN_APPROVED'));
