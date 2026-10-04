-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 7) - Faz S / S1e. Satış Siparişi: kaynak/kanal, vitrin sipariş no,
-- teslimat adresi + yöntemi + kargo, ödeme durumu/yöntemi/referansı, fiyat kilidi. Mevcut siparişler SALES_ORDER (ERP) sayılır.
ALTER TABLE sales_orders ADD COLUMN source_channel VARCHAR(20) NOT NULL DEFAULT 'SALES_ORDER';
ALTER TABLE sales_orders ADD COLUMN channel_order_no VARCHAR(50);
ALTER TABLE sales_orders ADD COLUMN ship_to_name VARCHAR(200);
ALTER TABLE sales_orders ADD COLUMN ship_to_phone VARCHAR(30);
ALTER TABLE sales_orders ADD COLUMN ship_to_address VARCHAR(500);
ALTER TABLE sales_orders ADD COLUMN ship_to_city VARCHAR(100);
ALTER TABLE sales_orders ADD COLUMN ship_to_district VARCHAR(100);
ALTER TABLE sales_orders ADD COLUMN ship_to_postal_code VARCHAR(20);
ALTER TABLE sales_orders ADD COLUMN delivery_method VARCHAR(20);
ALTER TABLE sales_orders ADD COLUMN shipping_carrier VARCHAR(50);
ALTER TABLE sales_orders ADD COLUMN shipping_fee NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE sales_orders ADD COLUMN payment_status VARCHAR(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE sales_orders ADD COLUMN payment_method VARCHAR(20);
ALTER TABLE sales_orders ADD COLUMN payment_reference VARCHAR(100);
ALTER TABLE sales_orders ADD COLUMN price_locked_at TIMESTAMP;
ALTER TABLE sales_orders ADD COLUMN price_lock_snapshot TEXT;
ALTER TABLE sales_orders ADD CONSTRAINT ck_sales_orders_source_channel
    CHECK (source_channel IN ('SALES_ORDER', 'POS', 'B2B', 'B2C', 'MARKETPLACE'));
ALTER TABLE sales_orders ADD CONSTRAINT ck_sales_orders_delivery_method
    CHECK (delivery_method IS NULL OR delivery_method IN ('SHIPMENT', 'PICKUP'));
ALTER TABLE sales_orders ADD CONSTRAINT ck_sales_orders_payment_status
    CHECK (payment_status IN ('NONE', 'PENDING', 'VERIFYING', 'PAID', 'FAILED', 'REFUNDED'));
-- Vitrin sipariş numarası kanal içinde tekil (aynı siparişin iki kez yazılmasını engeller).
CREATE UNIQUE INDEX ux_sales_orders_channel_order_no ON sales_orders (company_id, source_channel, channel_order_no)
    WHERE channel_order_no IS NOT NULL AND is_deleted = false;
