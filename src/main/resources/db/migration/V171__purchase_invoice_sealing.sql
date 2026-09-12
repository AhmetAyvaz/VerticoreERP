-- bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme": elle girilmiş bir taslak Satın Alma
-- faturasının, günler sonra gelen gerçek e-Fatura ile (kullanıcı onayıyla) AYNI kayda
-- birleştirilmesi.
ALTER TABLE purchase_invoices ADD COLUMN sealed_from_inbound_document_id BIGINT
    REFERENCES inbound_edocuments(id);
ALTER TABLE purchase_invoices ADD COLUMN sealed_at TIMESTAMP;
ALTER TABLE purchase_invoices ADD COLUMN sealed_by BIGINT REFERENCES users(id);

CREATE INDEX IF NOT EXISTS idx_purchase_invoices_sealed_from
    ON purchase_invoices (sealed_from_inbound_document_id)
    WHERE sealed_from_inbound_document_id IS NOT NULL;

ALTER TABLE inbound_edocuments ADD COLUMN matched_manual_invoice_id BIGINT
    REFERENCES purchase_invoices(id);

-- bkz. FAZ 6 aday-arama sorgusu: (company_id, supplier_id, status, issue_date) - küçük bir
-- tedarikçi-başına-taslak kümesi üzerinde çalışır, ek bir kompozit indeks GEREKMEZ (mevcut
-- company_id/supplier_id/status indeksleri yeterli); yalnızca mühürlü faturaları hariç tutan
-- kısmi indeks aday sorgusunu hızlandırır.
CREATE INDEX IF NOT EXISTS idx_purchase_invoices_unsealed_draft_by_supplier
    ON purchase_invoices (company_id, supplier_id, status)
    WHERE sealed_from_inbound_document_id IS NULL AND is_deleted = false;
