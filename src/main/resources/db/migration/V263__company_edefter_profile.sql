-- C6: GIB e-Defter (XBRL-GL) entityInformation zorunlu alanlari: bina no, faaliyet kodu, mali musavir bilgileri.
ALTER TABLE companies ADD COLUMN building_number VARCHAR(20);
ALTER TABLE companies ADD COLUMN nace_code VARCHAR(20);
ALTER TABLE companies ADD COLUMN accountant_name VARCHAR(200);
ALTER TABLE companies ADD COLUMN accountant_engagement VARCHAR(300);
ALTER TABLE companies ADD COLUMN accountant_phone VARCHAR(30);
ALTER TABLE companies ADD COLUMN accountant_email VARCHAR(150);
ALTER TABLE companies ADD COLUMN accountant_building_no VARCHAR(20);
ALTER TABLE companies ADD COLUMN accountant_street VARCHAR(200);
ALTER TABLE companies ADD COLUMN accountant_city VARCHAR(100);
ALTER TABLE companies ADD COLUMN accountant_zip VARCHAR(10);
ALTER TABLE companies ADD COLUMN accountant_country VARCHAR(100);
