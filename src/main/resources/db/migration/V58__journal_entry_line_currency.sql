-- bkz. AUDIT_REPORT.md bulgu 1.1 - "Döviz Kuru, Otomatik Yevmiye Postalamasında HİÇ
-- Uygulanmıyor". Kullanıcı talimatı: "yevmiye fişinde satırlara seçilebilmesi için para
-- birimi getirilmesi ve otomatik kur hesaplansın, kur farkı otomatik hesaplanarak
-- yevmiyeleştirilebilsin". journal_entry_lines'a döviz izlenebilirliği eklenir - debit/credit
-- HER ZAMAN TL (ledger para birimi) kalır, original_* alanları yalnızca İZLENEBİLİRLİK/
-- görüntüleme amaçlıdır (bir satırın "aslında" hangi döviz + hangi kurla hesaplandığını gösterir).

ALTER TABLE journal_entry_lines
    ADD COLUMN original_currency VARCHAR(3),
    ADD COLUMN original_amount NUMERIC(18,2),
    ADD COLUMN exchange_rate NUMERIC(18,6);
