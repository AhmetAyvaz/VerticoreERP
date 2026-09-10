-- bkz. PROGRESS madde 158 (kullanıcı direktifi) — "Grup Bazlı Anlaşma"
-- commercial_agreements.party_type artık CUSTOMER_GROUP / SUPPLIER_GROUP değerlerini de alır
-- (party_id bir party_groups.id'dir). Sütun 10 -> 20 karakter genişletilir.
ALTER TABLE commercial_agreements ALTER COLUMN party_type TYPE varchar(20);

COMMENT ON COLUMN commercial_agreements.party_type IS
  'madde 158: CUSTOMER|SUPPLIER (tek cari) veya CUSTOMER_GROUP|SUPPLIER_GROUP (party_groups.id). Grup anlasmasi, cariye dogrudan anlasma yoksa devreye girer.';
