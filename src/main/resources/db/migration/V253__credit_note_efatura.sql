-- DENETIM C4: alistan iade (biz malı tedarikciye geri gonderiyoruz) IADE tipli e-fatura ile GIB'e gonderilir.
ALTER TABLE credit_notes ADD COLUMN efatura_status VARCHAR(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE credit_notes ADD COLUMN efatura_uuid VARCHAR(100);
ALTER TABLE credit_notes ADD COLUMN gib_invoice_number VARCHAR(30);
ALTER TABLE credit_notes ADD COLUMN efatura_provider VARCHAR(30);
ALTER TABLE credit_notes ADD COLUMN efatura_send_error TEXT;
ALTER TABLE credit_notes ADD COLUMN efatura_sent_at TIMESTAMP;
