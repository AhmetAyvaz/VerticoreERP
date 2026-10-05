-- Commit'li kod (Company#isSystemReference, V308 tetikleyicisi) bu kolonu bekler; kolonu ekleyen geliştirme-DB'sine özgü onarım migration'ı (V302) depoda YOKTUR ve canlıya gitmemelidir.
-- Bu migration yalnızca kolonu güvenle ekler (yoksa); varsa hiçbir şey yapmaz. Veri kopyalamaz, şirket açmaz.
ALTER TABLE companies ADD COLUMN IF NOT EXISTS is_system_reference BOOLEAN NOT NULL DEFAULT false;
