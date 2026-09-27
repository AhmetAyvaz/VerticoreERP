-- Kullanıcı direktifi: "Paket sadece modül/fiyatlandırma için kalsın" - parametre/İş Akışı
-- ayrıntıları PAKETTEN GELMEZ, her şirket platform ekibi tarafından sihirbazda/Yönet ekranında
-- elle ayarlanır. V286'da eklenen "parameters" ve V291'de eklenen "workflow_overrides" geri alınır.
ALTER TABLE plans DROP COLUMN IF EXISTS parameters;
ALTER TABLE plans DROP COLUMN IF EXISTS workflow_overrides;
