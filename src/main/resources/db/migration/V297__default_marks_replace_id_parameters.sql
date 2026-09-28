-- Q6: kayıt kimliği (id) isteyen kontrol paneli parametreleri yerine kartlarda "varsayılan" işareti.
-- cash_bank_accounts.default_usages: virgülle ayrık kullanım belirteçleri (SALES_STANDARD, POS, VAN_SALES, PURCHASE_PAYMENT).
-- customers.retail_default: POS/perakende satışlarda müşteri seçilmediğinde kullanılan Nihai Tüketici carisi (şirket başına tek).
ALTER TABLE cash_bank_accounts ADD COLUMN default_usages VARCHAR(120) NOT NULL DEFAULT '';
ALTER TABLE customers ADD COLUMN retail_default BOOLEAN NOT NULL DEFAULT FALSE;
CREATE UNIQUE INDEX ux_customers_retail_default ON customers (company_id) WHERE retail_default AND NOT COALESCE(is_deleted, FALSE);

-- Eski parametre değerlerini kartlara taşı (yalnızca aynı şirkete ait geçerli kartlar; bir kart birden çok kullanım alabilir).
UPDATE cash_bank_accounts a SET default_usages = u.usages
FROM (SELECT a2.id, string_agg(DISTINCT m.usage, ',' ORDER BY m.usage) AS usages
      FROM cash_bank_accounts a2
      JOIN system_parameters p ON p.company_id = a2.company_id AND p.param_value ~ '^[0-9]+$' AND p.param_value::bigint = a2.id
      JOIN (VALUES ('SALES_INV_DEFAULT_CASH_ACCOUNT_ID', 'SALES_STANDARD'), ('POS_DEFAULT_CASH_ACCOUNT_ID', 'POS'),
                   ('SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID', 'VAN_SALES'), ('PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID', 'PURCHASE_PAYMENT')) m(k, usage)
        ON m.k = p.param_key
      WHERE COALESCE(a2.is_deleted, FALSE) = FALSE
      GROUP BY a2.id) u
WHERE a.id = u.id;

UPDATE customers c SET retail_default = TRUE
FROM system_parameters p
WHERE p.param_key = 'POS_DEFAULT_CUSTOMER_ID' AND p.company_id = c.company_id AND p.param_value ~ '^[0-9]+$'
  AND p.param_value::bigint = c.id AND COALESCE(c.is_deleted, FALSE) = FALSE;

DELETE FROM parameter_value WHERE param_key IN ('SALES_INV_DEFAULT_CASH_ACCOUNT_ID','POS_DEFAULT_CASH_ACCOUNT_ID',
    'SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID','PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID','POS_DEFAULT_CUSTOMER_ID','SALES_INV_DEFAULT_DUE_DAYS');
DELETE FROM system_parameters WHERE param_key IN ('SALES_INV_DEFAULT_CASH_ACCOUNT_ID','POS_DEFAULT_CASH_ACCOUNT_ID',
    'SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID','PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID','POS_DEFAULT_CUSTOMER_ID','SALES_INV_DEFAULT_DUE_DAYS');
