-- =====================================================================
-- PROGRESS madde 127 FAZ 1 - Müteselsil yevmiye numarası kolonları (spec §14-17).
--
-- Mevcut journal_entries.entry_number FORMATLI BİR STRING'dir (numaratörden;
-- "YEV-2026-0001" gibi) - yasal anlamdaki MÜTESELSİL (monoton, boşluksuz,
-- 1'den artan) yevmiye numarası DEĞİLDİR. AccountingReportController.journalBook
-- bunu OKUMA anında hesaplar (kalıcı değil, değişmez değil).
--
-- e-Defter numaralandırma motoru (FAZ 5) bu iki YENİ, NULLABLE kolonu doldurur:
--   journal_entries.edefter_journal_number  - fiş seviyesi müteselsil no
--   journal_entry_lines.edefter_line_number - satır seviyesi müteselsil no
-- Numaralandırma tamamlanıp dönem LOCKED olduktan sonra bu alanlar DEĞİŞTİRİLEMEZ
-- (spec §17 - immutability; sessiz yeniden numaralandırma YASAK).
--
-- Mevcut tüm posting/report kodu bu kolonları görmezden gelir (nullable) - sıfır regresyon.
-- =====================================================================

ALTER TABLE journal_entries ADD COLUMN IF NOT EXISTS edefter_journal_number BIGINT;
ALTER TABLE journal_entries ADD COLUMN IF NOT EXISTS edefter_period_id BIGINT REFERENCES edefter_periods(id);

ALTER TABLE journal_entry_lines ADD COLUMN IF NOT EXISTS edefter_line_number BIGINT;

-- Bir mali yıl içinde fiş müteselsil numarası benzersizdir (numaralandırma motoru garanti eder;
-- kısmi unique index yalnızca atanmış [NOT NULL] değerleri kapsar).
CREATE UNIQUE INDEX IF NOT EXISTS uq_journal_entries_edefter_no
    ON journal_entries (company_id, edefter_period_id, edefter_journal_number)
    WHERE edefter_journal_number IS NOT NULL;

CREATE INDEX IF NOT EXISTS ix_journal_entries_edefter_period
    ON journal_entries (edefter_period_id);
