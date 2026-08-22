-- =====================================================================
-- MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI — PHASE 1
-- (Database & Accounting Domain Model)
-- =====================================================================
-- bkz. PHASE 0 raporu (bu görev) — CONFLICT #1 ve #2, kullanıcı onayıyla
-- uygulanıyor.

-- =====================================================================
-- A. journal_entries.status (bkz. CONFLICT #1, ONAYLANDI) — additive,
-- DEFAULT 'POSTED' ile MEVCUT TÜM kayıtlar (hem OTOMATIK hem manuel)
-- bugünkü fiili davranışıyla (anında kesinleşmiş) TUTARLI kalır; yalnızca
-- BUNDAN SONRA oluşturulan MANUEL fişler DRAFT başlar (bkz.
-- JournalEntryController.create()). OTOMATIK (fatura kaynaklı, bkz.
-- JournalPostingService) fişler oluşturulduğu anda YİNE POSTED atanır —
-- bugünkü davranışla birebir tutarlı, semantik değişikliği YOK.
-- =====================================================================
ALTER TABLE journal_entries ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'POSTED';
CREATE INDEX idx_journal_entries_status ON journal_entries(company_id, status);

-- =====================================================================
-- B. chart_of_accounts finansal sınıflandırma alanları (bkz. PHASE 0
-- "CURRENT PROBLEMS #1" — Bilanço/Gelir Tablosu hiyerarşisi için gerekli).
-- normal_balance: ChartOfAccountImportService.defaultAccountTypeFor() ile
-- AYNI account_type -> DEBIT/CREDIT eşleme mantığı (bkz. yeni
-- AccountClassifier.java — tek kaynak, kod TEKRARI değil, aynı kuralın
-- SQL karşılığı). financial_statement_class: account_code'un İLK HANESİ ile
-- TDHP grup numarası eşlemesi (1=Dönen Varlık...5=Özkaynak, 6/7=Gelir
-- Tablosu hesapları -> NULL, bilanço dışı).
-- =====================================================================
ALTER TABLE chart_of_accounts ADD COLUMN normal_balance VARCHAR(10);
ALTER TABLE chart_of_accounts ADD COLUMN financial_statement_class VARCHAR(30);
ALTER TABLE chart_of_accounts ADD COLUMN is_selectable BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE chart_of_accounts SET normal_balance = CASE account_type
    WHEN 'AKTIF' THEN 'DEBIT'
    WHEN 'GIDER' THEN 'DEBIT'
    WHEN 'PASIF' THEN 'CREDIT'
    WHEN 'GELIR' THEN 'CREDIT'
    ELSE NULL
END;

UPDATE chart_of_accounts SET financial_statement_class = CASE LEFT(account_code, 1)
    WHEN '1' THEN 'DONEN_VARLIK'
    WHEN '2' THEN 'DURAN_VARLIK'
    WHEN '3' THEN 'KV_YABANCI_KAYNAK'
    WHEN '4' THEN 'UV_YABANCI_KAYNAK'
    WHEN '5' THEN 'OZKAYNAK'
    ELSE NULL
END;

-- bkz. GÖREV bölüm 14 (madde 47) - is_selectable bugüne kadar örtük bir
-- kuraldı (yalnızca ALT_HESAP fişte kullanılabilir, ChartOfAccountController/
-- JournalEntryController'da HARD-CODE edilmişti); artık gerçek bir kolon.
UPDATE chart_of_accounts SET is_selectable = TRUE WHERE account_level = 'ALT_HESAP';

-- =====================================================================
-- C. Mali Yıl (Fiscal Year) — bkz. CONFLICT #2 (ONAYLANDI): Branch/Şube
-- kavramı bu projede HİÇ yok, kapsam dışı bırakıldı; yalnızca
-- Company -> FiscalYear -> Data zinciri kuruluyor. Ayrı, bağımsız bir
-- tablo — hiçbir mevcut satırı etkilemez.
-- =====================================================================
CREATE TABLE fiscal_years (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMP,
    CONSTRAINT chk_fiscal_years_dates CHECK (end_date > start_date),
    CONSTRAINT uq_fiscal_years_company_range UNIQUE (company_id, start_date, end_date)
);
CREATE INDEX idx_fiscal_years_company ON fiscal_years(company_id);

-- bkz. Top Bar "Yıl" seçicisi (AppSelectionContext.tsx) - şu ana kadar saf
-- localStorage/sentetik [yıl-1, yıl, yıl+1] dizisiydi (backend'e hiç
-- bağlanmamıştı, PHASE 0'da bilinçli kapsam sınırı olarak tespit edildi);
-- artık GERÇEK bir Mali Yıl kaydına bağlanabilmesi için HER mevcut şirkete
-- (yalnızca company_id=1 değil, tabloda ne varsa) içinde bulunulan takvim
-- yılıyla örtüşen bir başlangıç kaydı seed edilir (additive, hiçbir veriyi
-- değiştirmez/silmez).
INSERT INTO fiscal_years (company_id, start_date, end_date, status, created_at)
SELECT c.id, date_trunc('year', now())::date, (date_trunc('year', now()) + interval '1 year' - interval '1 day')::date, 'OPEN', now()
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM fiscal_years fy
    WHERE fy.company_id = c.id AND fy.start_date = date_trunc('year', now())::date
);
