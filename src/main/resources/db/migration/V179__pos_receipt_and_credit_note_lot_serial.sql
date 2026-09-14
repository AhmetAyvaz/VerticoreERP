-- bkz. PROGRESS madde 193 - canlı bulgu (bug-hunting fork'u, 22. tur): POS Fişi ve İade (kit-dışı
-- dal) kalemlerinde lot/seri/SKT alanı HİÇ yoktu - stockLotService bu iki servise hiç enjekte
-- edilmemişti, lot/seri takipli üründe stock_lots kalıcı olarak bayat kalıyordu. V104'ün
-- invoice_items/purchase_invoice_items/delivery_note_items'a eklediği ÜÇLÜ (lot_no/serial_no/
-- expiry_date) + V176'nın invoice_items/delivery_note_items'a eklediği serial_numbers (miktar>1
-- SERIAL kalem için virgüllü liste) deseni burada da AYNEN uygulanır.

ALTER TABLE sales_pos_receipt_items ADD COLUMN IF NOT EXISTS lot_no VARCHAR(60);
ALTER TABLE sales_pos_receipt_items ADD COLUMN IF NOT EXISTS serial_no VARCHAR(80);
ALTER TABLE sales_pos_receipt_items ADD COLUMN IF NOT EXISTS expiry_date DATE;
ALTER TABLE sales_pos_receipt_items ADD COLUMN IF NOT EXISTS serial_numbers TEXT;

ALTER TABLE credit_note_items ADD COLUMN IF NOT EXISTS lot_no VARCHAR(60);
ALTER TABLE credit_note_items ADD COLUMN IF NOT EXISTS serial_no VARCHAR(80);
ALTER TABLE credit_note_items ADD COLUMN IF NOT EXISTS expiry_date DATE;
ALTER TABLE credit_note_items ADD COLUMN IF NOT EXISTS serial_numbers TEXT;

CREATE INDEX IF NOT EXISTS ix_pos_receipt_items_lot ON sales_pos_receipt_items (product_id, lot_no) WHERE lot_no IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_credit_note_items_lot ON credit_note_items (product_id, lot_no) WHERE lot_no IS NOT NULL;
