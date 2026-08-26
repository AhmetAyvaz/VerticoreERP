-- bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master promptu
-- bölüm 4 - Depolar Arası Transfer Fişi (header + kalemler). `credit_notes`/`credit_note_items`
-- ile AYNI yapısal desen (bkz. o tabloların şeması) izlenir.

CREATE TABLE stock_transfers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    transfer_number VARCHAR(50) NOT NULL,
    transfer_date TIMESTAMP NOT NULL,
    source_warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    target_warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    notes TEXT,
    -- COMPLETED: olusturulduğu an stok hareketleri islenmis (bu ekranda ayri bir onay adimi
    -- yok - kayit = transfer). CANCELLED: iptal edilmis, bagli 2 stock_movements kaydi da
    -- ters kayitla geri alinmis (bkz. StockTransferService#cancel).
    status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED',
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN NOT NULL DEFAULT false
);

CREATE UNIQUE INDEX ux_stock_transfers_number ON stock_transfers (company_id, transfer_number) WHERE is_deleted = false;
CREATE INDEX idx_stock_transfers_company ON stock_transfers (company_id);

CREATE TABLE stock_transfer_items (
    id BIGSERIAL PRIMARY KEY,
    stock_transfer_id BIGINT NOT NULL REFERENCES stock_transfers(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    quantity NUMERIC(18,3) NOT NULL,
    -- bkz. GÖREV bölüm 3.5 "Maliyet Eşitliği" - cikis VE giris hareketine YAZILAN unit_cost
    -- BİREBİR bu degerden turer (StockTransferService tek bir degeri iki recordOut/recordIn
    -- cagrisina da aynen gecirir) - transfer sirasinda maliyet degisimi MIMARI OLARAK imkansiz.
    unit_cost NUMERIC(18,2)
);

CREATE INDEX idx_stock_transfer_items_transfer ON stock_transfer_items (stock_transfer_id);
