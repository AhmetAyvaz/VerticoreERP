-- =====================================================================
-- PROGRESS madde 126 FAZ 5 - Pricing Engine belge satır entegrasyonu (spec §5).
--
-- Fatura satırlarına fiyat kaynağı + snapshot alanları. RULE-002 (Snapshot
-- Immutability): bu alanlar satır KAYDEDİLİRKEN doldurulur ve onaylanmış/
-- muhasebeleşmiş faturada BİR DAHA hesaplanmaz (SalesInvoiceService.approve
-- fiyata dokunmaz; update yalnızca DRAFT'ta - mevcut kural).
--
-- Kapsam notu: bu turda YALNIZCA invoice_items. Sipariş/İrsaliye/Teklif satır
-- entegrasyonu sonraki fazda (aynı desen); PricingEngine + /calculate-batch
-- zaten belge-bağımsız çalışır.
-- =====================================================================

ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS base_unit_price   NUMERIC(18,4);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS net_unit_price    NUMERIC(18,4);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS pricing_currency  VARCHAR(3);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS exchange_rate     NUMERIC(18,6);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS price_source_type VARCHAR(30);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS price_source_id   BIGINT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS price_rule_id     BIGINT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS agreement_id      BIGINT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS agreement_version INT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS is_price_overridden BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS override_reason   VARCHAR(1000);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS override_user_id  BIGINT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS pricing_snapshot  JSONB;
