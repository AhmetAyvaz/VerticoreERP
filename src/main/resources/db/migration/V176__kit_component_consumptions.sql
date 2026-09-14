-- bkz. PROGRESS madde 184 - Kit/BOM bileşen seviyesinde lot/seri izlenebilirliği.
-- Normal kalemlerde lot/seri bilgisi doğrudan invoice_items/delivery_note_items/
-- stock_voucher_items üzerindeki lot_no/serial_no alanına yazılır; kit satırı TEK bir kalem
-- satırıdır ama N bileşene karşılık gelir, bu yüzden bileşen-bazlı tüketimi kaydeden ayrı bir
-- tablo gerekir. DocumentChainService'in "RAW string tip ayracı" kalıbıyla üç belge türü için
-- tek tablo kullanılır (source_type: SALES_INVOICE | DELIVERY_NOTE | STOCK_VOUCHER).
CREATE TABLE kit_component_consumptions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    source_item_id BIGINT NOT NULL,
    kit_product_id BIGINT NOT NULL,
    component_product_id BIGINT NOT NULL,
    lot_no VARCHAR(60),
    serial_no VARCHAR(60),
    expiry_date DATE,
    quantity NUMERIC(18,3) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX idx_kcc_source ON kit_component_consumptions(source_type, source_item_id);

-- bkz. PROGRESS madde 184 - kit satır kalemi için çalışma-zamanı bileşen lot/seri seçimi,
-- create()/update() anında JSON olarak kalemin üzerinde saklanır (mevcut params_json/progress_json
-- kalıbıyla aynı - bkz. EdefterJob) - approve() ÇOK SONRA, ayrı bir istekte çağrılabildiğinden bu
-- veri kalıcı olmalı. serial_numbers: kit-dışı (plain) SERIAL takipli kalemde miktar>1 iken
-- kullanıcının seçtiği virgülle ayrılmış seri no listesi (StockVoucher'da YOK - madde 176 kararı).
ALTER TABLE invoice_items ADD COLUMN component_serial_selections_json TEXT;
ALTER TABLE invoice_items ADD COLUMN serial_numbers TEXT;
ALTER TABLE delivery_note_items ADD COLUMN component_serial_selections_json TEXT;
ALTER TABLE delivery_note_items ADD COLUMN serial_numbers TEXT;
ALTER TABLE stock_voucher_items ADD COLUMN component_serial_selections_json TEXT;
