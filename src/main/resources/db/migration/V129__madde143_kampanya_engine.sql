-- bkz. PROGRESS madde 143 - "Fiyat ve İndirimler" (madde 126) modülüne additive Kampanya katmanı.
-- KRİTİK: Mevcut commercial_agreements/price_lists/pricing_* şemasına DOKUNULMAZ; bu migration
-- tamamen EK tablolar + invoice_items'a 2 kolon ekler. CampaignEngine, PricingEngine.calculateLine()
-- ÜZERİNE (post-processing) çalışır - PricingEngine'in kendi iç zincirine hiç dokunmaz.

CREATE TABLE IF NOT EXISTS campaigns (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(200) NOT NULL,
    -- PERCENTAGE | AMOUNT | TIERED | PROMOTION | BASKET
    campaign_type VARCHAR(15) NOT NULL,
    start_date TIMESTAMP NOT NULL,
    end_date TIMESTAMP NOT NULL,
    -- küçük sayı önceliklidir (mevcut commercial_agreements.priority TERSİ yönde - burada
    -- Django spec'teki "küçük öncelikli" semantiği KORUNUR, karıştırılmasın).
    priority INTEGER NOT NULL DEFAULT 1,
    is_stackable BOOLEAN NOT NULL DEFAULT false,
    is_active BOOLEAN NOT NULL DEFAULT true,
    max_usage_limit INTEGER,
    current_usage_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    CONSTRAINT uq_campaign_code UNIQUE (company_id, code)
);
CREATE INDEX IF NOT EXISTS idx_campaigns_company_active ON campaigns(company_id, is_active);

CREATE TABLE IF NOT EXISTS campaign_conditions (
    id BIGSERIAL PRIMARY KEY,
    campaign_id BIGINT NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    -- sepet/BASKET kampanyalarında eşik; ürün/kategori kampanyalarında NULL.
    min_amount NUMERIC(18,2),
    min_quantity NUMERIC(18,4),
    -- Polimorfik-by-convention (bu kod tabanının genelindeki desen, bkz. CommercialAgreementRule.scopeId):
    -- gerçek FK kısıtı yok, uygulama katmanında doğrulanır.
    target_customer_group_id BIGINT,
    target_category_id BIGINT,
    target_product_id BIGINT
);
CREATE INDEX IF NOT EXISTS idx_campaign_conditions_campaign ON campaign_conditions(campaign_id);

CREATE TABLE IF NOT EXISTS campaign_rewards (
    id BIGSERIAL PRIMARY KEY,
    campaign_id BIGINT NOT NULL REFERENCES campaigns(id) ON DELETE CASCADE,
    discount_rate NUMERIC(9,4),
    discount_amount NUMERIC(18,2),
    gift_product_id BIGINT,
    gift_quantity NUMERIC(18,3)
);
CREATE INDEX IF NOT EXISTS idx_campaign_rewards_campaign ON campaign_rewards(campaign_id);

-- bkz. madde 143 karar #3 - InvoiceItem'a yalnızca 2 yeni kolon (manual_discount_applied YAZILMAZ,
-- mevcut invoice_items.is_price_overridden - madde 126 FAZ 6 - AYNEN kullanılır).
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS applied_campaign_id BIGINT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS is_promotional_gift BOOLEAN NOT NULL DEFAULT false;
