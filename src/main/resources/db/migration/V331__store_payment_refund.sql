-- bkz. Faz S / S7a - kartlı ödemenin iadesi/iptali: iyzico yanıtı (iptal ya da iade) ve zamanı.
ALTER TABLE store_payments ADD COLUMN refunded_at TIMESTAMP;
ALTER TABLE store_payments ADD COLUMN refund_method VARCHAR(10);
ALTER TABLE store_payments ADD CONSTRAINT ck_store_payments_refund_method CHECK (refund_method IS NULL OR refund_method IN ('CANCEL', 'REFUND'));
