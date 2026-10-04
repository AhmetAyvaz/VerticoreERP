-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 6) - Faz S / S1d. Kampanya: geçerli kanallar (virgülle ayrık;
-- NULL = tüm kanallar) ve kupon kodu (NULL = kodsuz, otomatik uygulanır; dolu = yalnız kod girilince uygulanır).
ALTER TABLE campaigns ADD COLUMN valid_channels VARCHAR(100);
ALTER TABLE campaigns ADD COLUMN coupon_code VARCHAR(40);
CREATE UNIQUE INDEX ux_campaigns_coupon_code ON campaigns (company_id, upper(coupon_code))
    WHERE coupon_code IS NOT NULL AND is_deleted = false;
