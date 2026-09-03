-- bkz. PROGRESS madde 131 (test.md GAP-16) - eşzamanlı düzenlenebilen kayıtlara
-- optimistic locking (JPA @Version) yayılması. Mevcut satırlar 0'dan başlar.
-- CommercialAgreement'te `version` zaten İŞ versiyonu (v1/v2) olduğundan lock kolonu
-- ayrı ad (`row_version`) alır; tutarlılık için 4 tabloda da `row_version` kullanılır.

ALTER TABLE journal_entries      ADD COLUMN IF NOT EXISTS row_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE employees            ADD COLUMN IF NOT EXISTS row_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE price_lists          ADD COLUMN IF NOT EXISTS row_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE commercial_agreements ADD COLUMN IF NOT EXISTS row_version BIGINT NOT NULL DEFAULT 0;

-- bkz. PROGRESS madde 131 (test.md GAP-15) - Idempotency-Key desteğinin kritik POST'lara
-- (fatura/sipariş oluşturma) yayılması. Payment/CheckNote'taki entity-kolonu deseni yerine
-- MERKEZİ tablo: her (şirket, kapsam, anahtar) en fazla bir kez işlenir; tekrar → mevcut kayıt.
CREATE TABLE IF NOT EXISTS idempotency_keys (
    id          BIGSERIAL PRIMARY KEY,
    company_id  BIGINT      NOT NULL,
    scope       VARCHAR(60) NOT NULL,
    idem_key    VARCHAR(160) NOT NULL,
    result_id   BIGINT,
    created_at  TIMESTAMP   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_idempotency_keys_scope
    ON idempotency_keys (company_id, scope, idem_key);
