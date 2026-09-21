-- =====================================================================
-- Muhasebe Hesap Tanimlari - Asama 2: yevmiye motorunda kodda SABIT yazili hesaplar "rol"e donustu
-- (bkz. AccountRole, docs/muhasebe-hesap-tanimlari-tasarim.md). Hesap kodu sirket basina bu tabloda tutulur;
-- rol tanimsizsa ilgili belge onayi engellenir (kod ici varsayilan YOK).
-- MEVCUT sirketlerde hicbir islem durmasin diye bugunku fiili hesap ACIK kayit olarak yazilir (tek seferlik);
-- YENI sirketlerde roller BOS baslar - kurulum Muhasebe > Kurulum > Muhasebe Hesap Tanimlari'ndan yapilir.
-- =====================================================================
CREATE TABLE accounting_account_roles (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    role_key VARCHAR(60) NOT NULL,
    account_code VARCHAR(20) NOT NULL,
    updated_by BIGINT,
    updated_at TIMESTAMP DEFAULT now()
);
CREATE UNIQUE INDEX ux_accounting_account_roles ON accounting_account_roles (company_id, role_key);

INSERT INTO accounting_account_roles (company_id, role_key, account_code)
SELECT c.id, r.role_key, r.account_code
FROM companies c
CROSS JOIN (VALUES
    ('STOCK_OPENING_COUNTERPART', '500.01'),
    ('STOCK_SURPLUS_INCOME', '679.02'),
    ('STOCK_SCRAP_EXPENSE', '689.05'),
    ('STOCK_SCRAP_VAT_OFFSET', '391.20'),
    ('SALES_CASH_ACCOUNT', '100.01'),
    ('SALES_RETURN_COGS_REVERSAL', '621.01'),
    ('PROMO_GIFT_COST', '631.01'),
    ('SPECIAL_TAX_OFFSET', '600.01'),
    ('ACCOMMODATION_TAX_PAYABLE', '360.06'),
    ('PURCHASE_WITHHOLDING_VAT_PAYABLE', '360.03'),
    ('FX_GAIN', '646.01'),
    ('FX_LOSS', '656.01'),
    ('BANK_FEE_EXPENSE', '770.03'),
    ('POS_CASH', '100.01'),
    ('POS_CREDIT_CARD', '108.01'),
    ('POS_MEAL_TICKET', '108.02'),
    ('POS_GIFT_CARD', '108.03'),
    ('POS_TRANSFER', '102.01'),
    ('PAYROLL_EXPENSE', '770.01'),
    ('PAYROLL_NET_PAYABLE', '335.01'),
    ('PAYROLL_SGK_PAYABLE', '361.01'),
    ('PAYROLL_TAX_PAYABLE', '360.01'),
    ('SEVERANCE_EXPENSE', '770.10'),
    ('WITHHOLDING_GVK94_PAYABLE', '360.09'),
    ('SMM_EXPENSE', '770.30'),
    ('SMM_INPUT_VAT', '191.20'),
    ('MUSTAHSIL_STOCK', '153.01')
) AS r(role_key, account_code);
