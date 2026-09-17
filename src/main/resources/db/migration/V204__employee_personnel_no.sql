-- bkz. UI Standardizasyon turu - Personel Listesi: kullanıcı "Personel No" adında, mevcut
-- "Sicil No" (employee_no) VE "SGK Sicil No" (sgk_registration_no) alanlarından TAMAMEN
-- BAĞIMSIZ, üçüncü bir tanımlayıcı alan istedi. Opsiyonel (NULL'a izin verilir) - mevcut
-- personel kayıtlarının hiçbirinde bir değer yok, kullanıcı formdan sonradan doldurur.
ALTER TABLE employees ADD COLUMN personnel_no VARCHAR(30);
