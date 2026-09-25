-- Şirketsiz platform hesabı (superadmin): hiçbir şirkete üyeliği olmayan, yalnızca platform paneline girebilen kullanıcı.
ALTER TABLE users ADD COLUMN IF NOT EXISTS platform_only BOOLEAN NOT NULL DEFAULT FALSE;
