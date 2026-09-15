-- bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" (Muhasebe > Tanımlamalar).
-- Ürün formundaki ÖTV/ÖİV alanları (isSpecialTaxLiable/specialTaxCode/specialTaxRate/
-- specialTaxFixedAmount) serbest metin yerine bu tanım tablosundan seçilir; SpecialTaxCalculator
-- nispi (%) VE maktu (₺/birim) tutarı BİRLİKTE topladığından (ya biri ya diğeri değil) her iki
-- alan da taşınır. Numerator/ProductType ile AYNI desen: (company_id, code) benzersiz, fiziksel
-- silme yok (yalnızca is_active governance).
CREATE TABLE special_tax_definitions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    code VARCHAR(30) NOT NULL,
    name VARCHAR(150) NOT NULL,
    gib_list_no VARCHAR(20),
    rate_percent NUMERIC(9, 4) NOT NULL DEFAULT 0,
    fixed_amount NUMERIC(18, 4) NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE UNIQUE INDEX ux_special_tax_definitions_company_code
    ON special_tax_definitions (company_id, lower(code));
