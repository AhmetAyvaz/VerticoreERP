-- bkz. PROGRESS madde 179 - canlı bulgu: StockCountingService.complete() sistem referans
-- miktarını complete() TIKLANDIĞI anda dondurüyordu, fiziksel sayımın YAPILDIĞI an değil - sayım
-- ile complete() arasında geçen sürede gerçek bir stok hareketi olursa, fark hesaplaması YÖN
-- DAHİL yanlış çıkabiliyordu. Bu tablo, sayım OLUŞTURULDUĞU anki depo bakiyesini (ürün başına)
-- bir kez dondurur - approve()'daki fark hesaplaması artık BUNU kullanır (complete() anındaki
-- canlı bakiyeyi değil). stock_counting_snapshots (complete() anında dondurulan, salt-okunur
-- GÖSTERİM amaçlı) buna dokunulmadı, ayrı bir kavram olarak kalır.
CREATE TABLE stock_counting_opening_balances (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    stock_counting_id BIGINT NOT NULL REFERENCES stock_countings (id),
    product_id BIGINT NOT NULL,
    system_quantity NUMERIC(18, 3) NOT NULL,
    captured_at TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (stock_counting_id, product_id)
);
