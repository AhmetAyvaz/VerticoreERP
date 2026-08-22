-- =====================================================================
-- MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI — PHASE 3
-- (Journal / Accounting Engine)
-- =====================================================================
-- bkz. GÖREV bölüm 25/60/70 - "Aynı anda iki kullanıcı kayıt yaptığında
-- duplicate journal number oluşmamalıdır" ve "[ ] Duplicate journal number
-- cannot occur". Kod incelemesinde GERÇEK bir hata bulundu:
-- `JournalEntryController`/`JournalPostingService` fiş numarasını
-- `journalEntryRepository.countByCompanyId(companyId) + 1` ile üretiyordu -
-- bu KLASİK bir race condition'dır (iki eşzamanlı istek AYNI count'u okuyup
-- AYNI numarayı üretebilir). Ayrıca `journal_entries.entry_number`de HİÇBİR
-- unique constraint yoktu (V1'den beri) - bu, çakışmayı SESSİZCE veritabanına
-- yazardı.
-- =====================================================================

-- A. Atomik, yarış-durumuna-dayanıklı sayaç tablosu (bkz. yeni
-- DocumentSequenceService.java) - tek bir `INSERT ... ON CONFLICT DO UPDATE
-- ... RETURNING` deyimiyle atomik olarak artırılır (Postgres'in satır
-- kilitleme garantisine dayanır).
CREATE TABLE document_sequences (
    company_id BIGINT NOT NULL REFERENCES companies(id),
    sequence_key VARCHAR(50) NOT NULL,
    current_value BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (company_id, sequence_key)
);

-- bkz. yorum - mevcut şirketler için sayaç, ZATEN VAR OLAN kayıt sayısından
-- başlatılır (eski `count()+1` mantığıyla TUTARLI bir başlangıç noktası,
-- daha önce üretilmiş numaralarla çakışmayı önler).
INSERT INTO document_sequences (company_id, sequence_key, current_value)
SELECT company_id, 'ACCT_JOURNAL', COUNT(*) FROM journal_entries GROUP BY company_id
ON CONFLICT (company_id, sequence_key) DO NOTHING;

-- B. Sayaç mekanizması yarış durumunu önlese de, ikinci bir savunma katmanı
-- (defense in depth) olarak veritabanı seviyesinde de kesin bir garanti -
-- (gerçek dev DB'de önceden hiç duplicate olmadığı `psql` ile doğrulandıktan
-- SONRA eklendi, bu yüzden güvenle uygulanabilir).
ALTER TABLE journal_entries ADD CONSTRAINT uq_journal_entries_company_number UNIQUE (company_id, entry_number);
