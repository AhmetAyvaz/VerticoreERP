-- bkz. UI/UX Yeniden Tasarım Paketi madde 8 - Kampanyalar Koşullar sekimi adım-adım sihirbaz:
-- "Müşteri" hedef tipi (belirli TEK müşteri - mevcut targetCustomerGroupId müşteri GRUBU içindi)
-- ve "Sepete Başka Ürün Eklenince Tetiklenen" değerlendirme tipi. trigger_by_other_line=true iken
-- target_product_id "bu ürün belgede HERHANGİ bir satırda mevcutsa" anlamına gelir (mevcut
-- line-local anlamından FARKLI) - bkz. CampaignEngine#matches / #applyTriggerCampaigns.
ALTER TABLE campaign_conditions ADD COLUMN target_customer_id BIGINT REFERENCES customers(id);
ALTER TABLE campaign_conditions ADD COLUMN trigger_by_other_line BOOLEAN NOT NULL DEFAULT FALSE;
