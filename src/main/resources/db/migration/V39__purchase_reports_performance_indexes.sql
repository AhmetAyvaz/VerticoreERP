-- bkz. "PURCHASING MODULE REPORTING EXTENSION (SUPPLIER AGING & PURCHASE ANALYSIS)" master
-- prompt - Satın Alma > Raporlar altına eklenen 2 yeni rapor (Tedarikçi Borç ve Yaşlandırma /
-- Tedarikçi Bazlı Satın Alma ve Ürün Analizi) için "Performance Guard": ham cari-hareket/
-- fatura tablosu tam taranmadan, indeksli dar bir erişim yolu kullanılır - bkz.
-- V37__reports_overhaul_schema.sql'deki (madde 69) satış tarafı AYNI ilkenin tedarik tarafı
-- karşılığı (idx_invoices_aging_lookup / idx_invoices_company_status_date / idx_payments_
-- customer_lookup'ın BİREBİR eşleniği).

-- Rapor 1 (Tedarikçi Borç ve Yaşlandırma) - FIFO için açık (APPROVED, vade tarihli) alım
-- faturalarının tedarikçi+tarih sıralı taranması. PurchaseInvoice'ta Invoice'un aksine bir
-- payment_type (Peşin/Açık Hesap) ayrımı YOK - tüm onaylı, vade tarihli alım faturaları
-- potansiyel olarak açık borç taşıyabilir.
CREATE INDEX IF NOT EXISTS idx_purchase_invoices_aging_lookup
    ON purchase_invoices (company_id, status, supplier_id, invoice_date)
    WHERE is_deleted = false;

-- Rapor 2 (Tedarikçi Bazlı Satın Alma Analizi) - WHERE company_id=? AND status='APPROVED' AND
-- invoice_date BETWEEN ? AND ? erişim yolu.
CREATE INDEX IF NOT EXISTS idx_purchase_invoices_company_status_date
    ON purchase_invoices (company_id, status, invoice_date)
    WHERE is_deleted = false;

-- FIFO'da eşlenmemiş (matched_invoice_id NULL) tedarikçi ödemelerinin havuzlanması için -
-- idx_payments_customer_lookup (madde 69) yalnızca party_type='CUSTOMER' kısmi indeksiydi, bu
-- onun SUPPLIER karşılığıdır.
CREATE INDEX IF NOT EXISTS idx_payments_supplier_lookup
    ON payments (party_id, party_type, status, payment_date)
    WHERE party_type = 'SUPPLIER';
