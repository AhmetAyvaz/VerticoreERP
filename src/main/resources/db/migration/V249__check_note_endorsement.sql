-- Çek/senet cirosu: ciro edilen tedarikçi ve ciro yevmiyesi.
ALTER TABLE checks_notes ADD COLUMN IF NOT EXISTS endorsed_supplier_id BIGINT;
ALTER TABLE checks_notes ADD COLUMN IF NOT EXISTS endorsement_journal_entry_id BIGINT;
