-- bkz. PROGRESS madde 133 FAZ B / FAZ A'dan devralınan kısmi maddeler:
--   [TC-BORDRO-008] İcra/Nafaka 1/4 sınır tablosu + kesinti yevmiyesi
--   [TC-DEPO-001]   İrsaliye → stok lot seçimi (kolonlar V104'te hazır, wiring bu turda)
--   [TC-MIZAN-004]  Kasa/Banka döviz değerlemesi (FxRevaluationService genişletildi)

-- ═══ İCRA / NAFAKA DOSYALARI ═══
CREATE TABLE IF NOT EXISTS employee_garnishments (
    id                BIGSERIAL PRIMARY KEY,
    company_id        BIGINT       NOT NULL,
    employee_id       BIGINT       NOT NULL,
    file_no           VARCHAR(60)  NOT NULL,
    execution_office  VARCHAR(150),
    creditor          VARCHAR(150),
    type              VARCHAR(10)  NOT NULL DEFAULT 'DIGER',  -- NAFAKA | DIGER
    total_amount      NUMERIC(18,2) NOT NULL DEFAULT 0,
    monthly_amount    NUMERIC(18,2) NOT NULL DEFAULT 0,
    remaining_amount  NUMERIC(18,2) NOT NULL DEFAULT 0,
    priority          INT          NOT NULL DEFAULT 100,
    status            VARCHAR(15)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | CLOSED
    start_date        DATE,
    created_at        TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_emp_garnishments_emp ON employee_garnishments (company_id, employee_id, status);

-- İcra kesintisi bordro 360 kovasına zaten dahil ediliyor (PayrollLine.garnishmentDeduction,
-- madde 132); burada yalnızca çoklu dosya + 1/4 sınır + nafaka önceliği tablosu eklendi.
