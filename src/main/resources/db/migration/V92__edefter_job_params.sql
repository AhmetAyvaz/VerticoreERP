-- =====================================================================
-- PROGRESS madde 127 FAZ 2 - edefter_jobs'a enqueue parametreleri (idempotency
-- anahtarı bunlardan türetilir; runner çalıştırılırken JSON'dan çözülür).
-- =====================================================================
ALTER TABLE edefter_jobs ADD COLUMN IF NOT EXISTS params_json JSONB;
