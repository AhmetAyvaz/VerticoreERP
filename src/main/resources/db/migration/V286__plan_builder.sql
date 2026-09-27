-- Paket oluşturucu: her paket, modül setinin yanı sıra varsayılan parametre değerleri de taşıyabilir
-- (bkz. araştırma: plan_entitlements deseni - "Business planı: 10.000 export/ay" gibi).
ALTER TABLE plans ADD COLUMN IF NOT EXISTS parameters TEXT NOT NULL DEFAULT '{}';
