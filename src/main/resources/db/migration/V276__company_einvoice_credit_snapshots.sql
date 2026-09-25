-- Platform paneli: şirket başına e-Fatura kontör (entegratör kredisi) anlık görüntüleri; günlük ve elle yenilemeyle dolar.
CREATE TABLE IF NOT EXISTS company_einvoice_credit_snapshots (
    id                   BIGSERIAL PRIMARY KEY,
    company_id           BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    provider             VARCHAR(30) NOT NULL,
    credits              INTEGER,
    last_bought_quantity INTEGER,
    contract_end         DATE,
    is_prepaid           BOOLEAN,
    need_to_buy          BOOLEAN,
    detail               TEXT,
    error_message        VARCHAR(500),
    captured_at          TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_einv_credit_company_time ON company_einvoice_credit_snapshots (company_id, captured_at DESC);
