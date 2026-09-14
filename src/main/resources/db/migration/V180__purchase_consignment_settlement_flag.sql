-- bkz. PROGRESS madde 194 - canlı bulgu (bug-hunting fork'u, 23. tur): madde 173'ün SALES/OUT
-- (Konsinye Sat) için kurduğu "isConsignmentSettlement" mimarisinin PURCHASE/IN (Konsinye Al)
-- simetriği hiç yoktu - tedarikçi konsinyesi bakiyesi kalıcı olarak kapatılamıyordu.
ALTER TABLE purchase_invoice_items
    ADD COLUMN is_consignment_settlement BOOLEAN NOT NULL DEFAULT FALSE;
