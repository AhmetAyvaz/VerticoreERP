ALTER TABLE invoice_items
    ADD COLUMN is_consignment_settlement BOOLEAN NOT NULL DEFAULT FALSE;
