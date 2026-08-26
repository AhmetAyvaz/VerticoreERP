-- =====================================================================
-- "YEVMİYE OTOMASYONU MİMARİSİ VE GÖRSEL KURAL OLUŞTURUCU (PHASE 2)"
-- master promptu bölüm 1/3 - posting_rules.name eklendi: PostingRuleController
-- artık tam CRUD (create/update/delete/duplicate/toggle-active) destekliyor
-- ve kullanıcının "Yeni Kural Ekle" modalından girdiği bir "Kural Adı" kalıcı
-- olmalı (eskiden Faz 1'in salt-okunur görünümünde kural adı hiç YOKTU, kart
-- başlığında event_type ham enum kodu gösteriliyordu).
-- =====================================================================

ALTER TABLE posting_rules ADD COLUMN name VARCHAR(150);

-- V2__seed_posting_rules.sql'deki 5 kuralın kendi SQL yorumlarında zaten
-- belgelenen açıklayıcı adları (backfill, NOT NULL kısıtından önce).
UPDATE posting_rules SET name = 'Vadeli Satış Faturası' WHERE id = 1 AND name IS NULL;
UPDATE posting_rules SET name = 'Peşin Satış Faturası' WHERE id = 2 AND name IS NULL;
UPDATE posting_rules SET name = 'Satış İadesi' WHERE id = 3 AND name IS NULL;
UPDATE posting_rules SET name = 'Satın Alma Faturası' WHERE id = 4 AND name IS NULL;
UPDATE posting_rules SET name = 'Satın Alma İadesi' WHERE id = 5 AND name IS NULL;
-- yukarıdaki id'lerle eşleşmeyen (ör. daha önce test amaçlı elle eklenmiş) satırlar için
-- son bir güvenlik ağı - NOT NULL kısıtı bu yüzden asla ihlal edilmez.
UPDATE posting_rules SET name = 'Kural #' || id WHERE name IS NULL;

ALTER TABLE posting_rules ALTER COLUMN name SET NOT NULL;
