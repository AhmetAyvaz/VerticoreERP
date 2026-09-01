-- =====================================================================
-- PROGRESS madde 117 - "Plasiyer / Satış Temsilcisi Modülü" (kullanıcının
-- güncellenmiş talimatı - modal DEĞİL, Müşteri Ekleme deseninde TAM SAYFA form).
--
-- madde 116'da Satış Teklifi/Siparişi entity'lerinde `sales_representative_id`
-- (Long, nullable) alanı VARDI ama kaynağı yoktu (bilinçli kapsam notu). Bu
-- migration o kaynağı sağlar: `sales_representatives` master-data tablosu.
-- =====================================================================

CREATE TABLE sales_representatives (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    -- Plasiyer Kodu - PLS-001 formatında atomik üretilir (DocumentSequenceService),
    -- kullanıcı elle de girebilir; (company_id, code) benzersiz.
    code VARCHAR(30) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    -- TC No / VKN - yasal/prim takibi için, opsiyonel.
    national_id VARCHAR(20),
    -- INTERNAL = Bordrolu personel, EXTERNAL = Acente / primli dış satış.
    employment_type VARCHAR(10) NOT NULL DEFAULT 'INTERNAL',
    phone VARCHAR(30),
    email VARCHAR(255),
    -- Sorumlu Bölge / Şehir.
    region VARCHAR(150),
    -- Prim Oranı (%) - EXTERNAL için anlamlı, prim/hakediş hesaplarında kullanılır.
    commission_rate NUMERIC(5,2) NOT NULL DEFAULT 0.00,
    is_active BOOLEAN NOT NULL DEFAULT true,
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Kısmi (partial) benzersizlik: yalnızca SİLİNMEMİŞ kayıtlar arasında (company_id, code)
-- benzersizdir - soft-delete edilmiş bir plasiyerin kodu yeniden kullanılabilir
-- (SalesRepresentativeService.existsByCompanyIdAndCodeAndIsDeletedFalse ile tutarlı).
CREATE UNIQUE INDEX ux_sales_representatives_code
    ON sales_representatives (company_id, code) WHERE is_deleted = false;
CREATE INDEX idx_sales_representatives_company ON sales_representatives (company_id);
CREATE INDEX idx_sales_representatives_active ON sales_representatives (company_id, is_active) WHERE is_deleted = false;

-- bkz. sales_orders.sales_representative_id / sales_offers.sales_representative_id (V75) -
-- artık gerçek bir FK hedefi var. Kod tabanı konvansiyonu gereği alan düz BIGINT olarak
-- KALIR (customer_id/product_id gibi - mantıksal referans, @ManyToOne değil); yine de
-- silme/tutarlılık güvencesi için FK kısıtı eklenir (nullable, ON DELETE yok - plasiyer
-- yalnızca soft-delete edilir).
ALTER TABLE sales_orders
    ADD CONSTRAINT fk_sales_orders_sales_rep
    FOREIGN KEY (sales_representative_id) REFERENCES sales_representatives(id);

ALTER TABLE sales_offers
    ADD CONSTRAINT fk_sales_offers_sales_rep
    FOREIGN KEY (sales_representative_id) REFERENCES sales_representatives(id);
