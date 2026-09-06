-- bkz. test.md 2. tur BUG-R2-002 — Dönem Sonu Kapanış: reverse → re-run → reverse döngüsü kırık
--
-- period_end_closings tablosundaki UNIQUE (company_id, period_year, period_month, kind, status)
-- kısıtı, bir dönem için İKİNCİ bir REVERSED satırının oluşmasını engelliyordu:
--   transfer-result → reverse (status=REVERSED) → transfer-result (yeni POSTED) → reverse
--   → 23505 duplicate key (company_id, year, month, kind, 'REVERSED') → HTTP 400 (opak mesaj)
--
-- Oysa servis mantığı (findBy...AndStatus('POSTED')) yalnızca TEK bir AKTİF (POSTED) kapanışa
-- izin vermeyi hedefliyor; REVERSED geçmişi sınırsız olmalı. Tam kısıt yerine YALNIZCA POSTED
-- satırlar için partial unique index kullanılır.

ALTER TABLE period_end_closings
    DROP CONSTRAINT IF EXISTS period_end_closings_company_id_period_year_period_month_kin_key;

-- güvenlik: olası başka isimlerle oluşmuş aynı kısıtı da düşür
DO $$
DECLARE c record;
BEGIN
    FOR c IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'period_end_closings'::regclass AND contype = 'u'
    LOOP
        EXECUTE format('ALTER TABLE period_end_closings DROP CONSTRAINT %I', c.conname);
    END LOOP;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS ux_period_end_closings_active
    ON period_end_closings (company_id, period_year, period_month, kind)
    WHERE status = 'POSTED';
