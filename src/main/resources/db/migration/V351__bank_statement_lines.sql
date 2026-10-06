-- bkz. PROGRESS.md Faz T / T4b - banka ekstresinden yüklenen hesaba GİREN hareketler (havale/EFT) ve vitrin siparişiyle eşleşme durumu.
-- line_hash: aynı ekstrenin yeniden yüklenmesinde satırların çift işlenmesini engeller (hesap bazında tekil).
CREATE TABLE bank_statement_lines (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    cash_bank_account_id BIGINT NOT NULL REFERENCES cash_bank_accounts(id),
    import_batch VARCHAR(40) NOT NULL,
    tx_date DATE NOT NULL,
    amount NUMERIC(18,2) NOT NULL CHECK (amount > 0),
    description VARCHAR(500),
    sender_name VARCHAR(200),
    bank_reference VARCHAR(100),
    line_hash VARCHAR(64) NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'UNMATCHED' CHECK (status IN ('UNMATCHED', 'MATCHED', 'IGNORED')),
    channel_order_id BIGINT REFERENCES channel_orders(id),
    payment_id BIGINT,
    match_method VARCHAR(10) CHECK (match_method IS NULL OR match_method IN ('AUTO', 'MANUAL')),
    matched_at TIMESTAMP,
    matched_by BIGINT,
    note VARCHAR(300),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    created_by BIGINT,
    CONSTRAINT ux_bank_statement_line UNIQUE (company_id, cash_bank_account_id, line_hash)
);
CREATE INDEX ix_bank_statement_lines_status ON bank_statement_lines (company_id, status, tx_date DESC);
