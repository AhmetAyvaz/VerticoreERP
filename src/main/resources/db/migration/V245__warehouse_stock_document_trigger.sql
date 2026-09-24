-- Depo bazlı "stok hareketi hangi belgede" kuralı: DELIVERY_NOTE (yalnız irsaliye) / INVOICE (yalnız fatura)
-- / FIRST_DOCUMENT (ilk gelen belge). Eski INVOICE değeri bugünkü davranışı (irsaliye yoksa fatura) ifade
-- ediyordu; o davranış FIRST_DOCUMENT'a taşınır, INVOICE artık yalnız fatura demektir.
ALTER TABLE warehouses ALTER COLUMN inbound_trigger_type TYPE VARCHAR(20);
ALTER TABLE warehouses ALTER COLUMN outbound_trigger_type TYPE VARCHAR(20);
UPDATE warehouses SET inbound_trigger_type = 'FIRST_DOCUMENT' WHERE inbound_trigger_type IN ('INVOICE', 'ORDER');
UPDATE warehouses SET outbound_trigger_type = 'FIRST_DOCUMENT' WHERE outbound_trigger_type IN ('INVOICE', 'ORDER');
ALTER TABLE warehouses ALTER COLUMN inbound_trigger_type SET DEFAULT 'FIRST_DOCUMENT';
ALTER TABLE warehouses ALTER COLUMN outbound_trigger_type SET DEFAULT 'FIRST_DOCUMENT';
