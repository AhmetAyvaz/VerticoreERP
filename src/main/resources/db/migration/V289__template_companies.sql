-- Şablon Şirket: herhangi bir şirket "şablon" işaretlenebilir; yeni şirket kurulurken hangi şablon şirketten
-- klonlanacağı (roller, hesap planı, master data, numaratör, belge şablonları) seçilir. Destek oturumu gerekmez -
-- platform yöneticisi normal Yapılandırma Erişimi ile şablon şirketi kendi ekranlarından hazırlar.
ALTER TABLE companies ADD COLUMN IF NOT EXISTS is_template BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE companies SET is_template = TRUE WHERE id = 1;
