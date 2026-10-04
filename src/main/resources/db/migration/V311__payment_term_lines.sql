-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 4) - Faz S / S1b. Çok satırlı ödeme planı.
-- Satırı olmayan ödeme koşulu, payment_terms.term_days ile TEK satırlı plan sayılır (geriye uyumlu).
CREATE TABLE payment_term_lines (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    payment_term_id BIGINT NOT NULL REFERENCES payment_terms(id),
    line_no INTEGER NOT NULL,
    line_type VARCHAR(12) NOT NULL,          -- PERCENT | FIXED | REMAINDER
    line_value NUMERIC(18,2),                -- PERCENT: yüzde, FIXED: tutar, REMAINDER: boş
    offset_type VARCHAR(10) NOT NULL,        -- DAYS: fatura tarihi + gün | MONTH_END: ay sonu + gün
    offset_days INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT ux_payment_term_lines UNIQUE (payment_term_id, line_no),
    CONSTRAINT ck_payment_term_lines_type CHECK (line_type IN ('PERCENT', 'FIXED', 'REMAINDER')),
    CONSTRAINT ck_payment_term_lines_offset CHECK (offset_type IN ('DAYS', 'MONTH_END') AND offset_days BETWEEN 0 AND 3650)
);
CREATE INDEX ix_payment_term_lines_term ON payment_term_lines (company_id, payment_term_id, line_no);
