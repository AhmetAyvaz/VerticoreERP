-- bkz. PROGRESS madde 143 FAZ 3 - Sepet (BASKET) kampanyası + kullanım limiti.
-- CampaignEngine, belge-geneli net matrahı eşiği geçen aktif BASKET kampanyasını çözer ve
-- indirimi satırların KDV-oranı gruplarına ORANTILI dağıtır (ADIM 3.2). Sonuç fatura başlığında
-- saklanır (özet kartında "Sepet Kampanya İndirimi" satırı). currentUsageCount onayda atomik
-- artar, iptalde azalır (mevcut approve/cancel simetrisi - StockMovement/JournalEntry ile AYNI).

ALTER TABLE invoices ADD COLUMN IF NOT EXISTS basket_campaign_id BIGINT;
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS basket_campaign_discount_amount NUMERIC(18,2) NOT NULL DEFAULT 0;
