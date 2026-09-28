-- KDV oranları şirketin KDV Oranları tablosundan (VAT_RATE), fatura tipi belge doğası gereği SATIS,
-- fatura senaryosu belgede kullanıcı tarafından seçilir; perakende TCKN mevzuat sabiti. Bu yüzden
-- ilgili kontrol paneli parametreleri kaldırıldı.
DELETE FROM parameter_value WHERE param_key IN ('ORDER_ALLOWED_VAT_RATES','SYS_DEFAULT_VAT_RATE','SALES_INV_DEFAULT_PROFILE','SALES_INV_DEFAULT_TYPE','SALES_DEFAULT_RETAIL_TCKN','PURCH_INV_DEFAULT_PROFILE','PURCH_INV_DEFAULT_TYPE');
DELETE FROM system_parameters WHERE param_key IN ('ORDER_ALLOWED_VAT_RATES','SYS_DEFAULT_VAT_RATE','SALES_INV_DEFAULT_PROFILE','SALES_INV_DEFAULT_TYPE','SALES_DEFAULT_RETAIL_TCKN','PURCH_INV_DEFAULT_PROFILE','PURCH_INV_DEFAULT_TYPE');
