-- bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt. İki sayfa (Sayfa 1:
-- /stock/counting/scanner "Kör Sayım" veri toplama, Sayfa 2: /stock/counting/diff-analysis
-- Fark/Onay) TEK bir sayım oturumunu (`stock_countings` + `stock_counting_lines`) paylaşır.
--
-- "Snapshot ve Dondurma Mimarisi" - GÖREV'in "stock_snapshots tablosuna dondurularak
-- kilitlenir" ifadesi, dondurulan sistem stoğunun HER SAYIM SATIRINA ait, o satırın kendi
-- ürünü/deposu için tek bir değer olması nedeniyle AYRI bir tablo yerine
-- `stock_counting_lines.system_quantity` kolonu olarak modellendi (satır zaten
-- product_id+stock_counting_id ile benzersiz - ayrı bir tabloya normalize etmek gereksiz bir
-- JOIN'e yol açardı). Kolon [Sayımı Tamamla]'ya kadar NULL kalır (henüz dondurulmamış); o an
-- ilgili deponun o ürün için GERÇEK bakiyesi (bkz. StockCountingService#freezeSystemQuantities
-- - stock_movements üzerinden warehouse_id bazlı SUM(quantity_in)-SUM(quantity_out), ÇÜNKÜ
-- products.current_stock TÜM depoların TOPLAMIdır, tek bir deponun bakiyesi DEĞİL - bkz.
-- PROGRESS.md madde 40.H "Depo-bazlı gerçek stok bakiyesi" backlog notu) BİR KEZ hesaplanıp
-- buraya yazılır ve bir daha DEĞİŞMEZ (dondurulmuş/kilitli).
CREATE TABLE stock_countings (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    counting_number VARCHAR(50) NOT NULL,
    warehouse_id BIGINT NOT NULL,
    responsible_name VARCHAR(150),
    -- DRAFT (Sayfa 1'de sayılıyor) -> COMPLETED (dondurulmuş, Sayfa 2'de onay bekliyor) ->
    -- APPROVED (stok hareketleri islendi, kilitli) | CANCELLED.
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    completed_at TIMESTAMP,
    approved_at TIMESTAMP,
    UNIQUE (company_id, counting_number)
);
CREATE INDEX idx_stock_countings_company_status ON stock_countings (company_id, status);

CREATE TABLE stock_counting_lines (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    stock_counting_id BIGINT NOT NULL REFERENCES stock_countings (id),
    product_id BIGINT NOT NULL,
    -- Son okutulan barkod (denetim/izlenebilirlik icin - ayni urunun birden fazla barkodu
    -- olabilecegi icin - bkz. product_barcodes, madde 45) - satirin KENDISI product_id bazlidir.
    barcode VARCHAR(50),
    counted_quantity NUMERIC(18, 3) NOT NULL DEFAULT 0,
    system_quantity NUMERIC(18, 3),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (stock_counting_id, product_id)
);
CREATE INDEX idx_stock_counting_lines_counting ON stock_counting_lines (stock_counting_id);
