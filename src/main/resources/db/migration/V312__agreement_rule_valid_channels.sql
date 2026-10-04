-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 5) - Faz S / S1c. Cari Anlaşma ticari kısıt kuralları
-- (MIN_QUANTITY, QUANTITY_STEP, MIN_CART_AMOUNT, CATALOG_VISIBLE, CATALOG_HIDDEN; rule_type zaten serbest metin)
-- için geçerli kanallar: virgülle ayrık (POS,SALES_ORDER,B2B,B2C,MARKETPLACE); NULL = tüm kanallar.
ALTER TABLE commercial_agreement_rules ADD COLUMN valid_channels VARCHAR(100);
