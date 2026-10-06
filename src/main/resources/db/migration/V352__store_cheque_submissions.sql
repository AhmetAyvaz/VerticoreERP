-- bkz. PROGRESS.md Faz T / T6a - B2B bayinin vitrinde bildirdiği çek/senetler (birden çok olabilir) ve ön/arka fotoğrafları.
-- Akış: bayi bildirir (SUBMITTED) -> Finans fotoğrafla karşılaştırıp alanları düzeltir ve onaylar (APPROVED; sipariş düşer) -> fiziksel evrak gelince
-- Finans "teslim alındı" der (RECEIVED; ERP çek/senet portföyüne girer, check_note_id dolar).
CREATE TABLE store_cheque_submissions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    channel_order_id BIGINT NOT NULL REFERENCES channel_orders(id),
    instrument_type VARCHAR(10) NOT NULL CHECK (instrument_type IN ('CEK', 'SENET')),
    instrument_number VARCHAR(50) NOT NULL,
    bank_name VARCHAR(100),
    branch_name VARCHAR(100),
    account_no VARCHAR(40),
    drawer_name VARCHAR(200),
    drawer_tax_no VARCHAR(20),
    issue_date DATE,
    issue_place VARCHAR(100),
    guarantor_name VARCHAR(200),
    due_date DATE NOT NULL,
    amount NUMERIC(18,2) NOT NULL CHECK (amount > 0),
    status VARCHAR(12) NOT NULL DEFAULT 'SUBMITTED' CHECK (status IN ('SUBMITTED', 'APPROVED', 'RECEIVED', 'REJECTED', 'CANCELLED')),
    reviewed_by BIGINT,
    reviewed_at TIMESTAMP,
    received_by BIGINT,
    received_at TIMESTAMP,
    check_note_id BIGINT,
    note VARCHAR(300),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_store_cheque_submissions_order ON store_cheque_submissions (channel_order_id);
CREATE INDEX ix_store_cheque_submissions_status ON store_cheque_submissions (company_id, status, created_at DESC);

-- Fotoğraflar önce yüklenir (submission_id boş), sipariş verilince çek/senede bağlanır. Sahibi yükleyen vitrin hesabıdır.
CREATE TABLE store_cheque_images (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    account_id BIGINT NOT NULL,
    submission_id BIGINT REFERENCES store_cheque_submissions(id) ON DELETE CASCADE,
    side VARCHAR(5) NOT NULL CHECK (side IN ('FRONT', 'BACK')),
    content_type VARCHAR(30) NOT NULL,
    size_bytes INTEGER NOT NULL,
    data BYTEA NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_store_cheque_images_submission ON store_cheque_images (submission_id);
CREATE INDEX ix_store_cheque_images_orphans ON store_cheque_images (created_at) WHERE submission_id IS NULL;

-- ERP çek/senet kaydı artık diğer ERP'lerdeki ayrıntıyı da taşır (şube, hesap no, keşideci/borçlu, keşide tarihi/yeri, kefil).
ALTER TABLE checks_notes ADD COLUMN branch_name VARCHAR(100);
ALTER TABLE checks_notes ADD COLUMN account_no VARCHAR(40);
ALTER TABLE checks_notes ADD COLUMN drawer_name VARCHAR(200);
ALTER TABLE checks_notes ADD COLUMN drawer_tax_no VARCHAR(20);
ALTER TABLE checks_notes ADD COLUMN issue_date DATE;
ALTER TABLE checks_notes ADD COLUMN issue_place VARCHAR(100);
ALTER TABLE checks_notes ADD COLUMN guarantor_name VARCHAR(200);
