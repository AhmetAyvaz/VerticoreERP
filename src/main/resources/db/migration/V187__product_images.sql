-- bkz. UI/UX Yeniden Tasarım Paketi madde 11 - Ürün çoklu resim. Company.logo_data_uri ile AYNI
-- desen (base64 data URI, doğrudan DB'de) - ayrı bir kimlik-doğrulamalı dosya-servis ucu
-- gerekmez (<img src> tarayıcıda custom Authorization header taşımaz), diske yazan
-- upload servislerinin CWD'ye bağlı yol riskinden (bkz. [[isolated-backend-uploads-path-risk]])
-- de kaçınılır. İstemci yüklemeden önce görseli makul bir boyuta küçültür (bkz.
-- ProductImageGallery.tsx) - satır boyutu kontrol altında kalır.
CREATE TABLE product_images (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    image_data_uri TEXT NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT now()
);

CREATE INDEX ix_product_images_company_product ON product_images (company_id, product_id, sort_order);
