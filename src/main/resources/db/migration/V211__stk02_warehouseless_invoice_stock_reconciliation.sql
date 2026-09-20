-- bkz. test.md STK-01/02 - onaylı satış faturalarının bir kısmında Depo hiç seçilmemişti; bu
-- fatura satırları o depoda stok DÜŞÜRMEDEN Product.currentStock'u (şirket geneli toplam)
-- doğru şekilde azalttı - fakat warehouse_stock (depo bazlı kırılım) hiç güncellenmedi, bu yüzden
-- sum(warehouse_stock.quantity) artık Product.currentStock'tan DÜŞÜK kaldı (STK-02'nin kaynağı).
--
-- Bu satırların GERÇEKTE hangi depodan çıktığı kayıt altına alınmadığından (warehouse_id NULL)
-- geriye dönük KESİN bir cevap YOK - uydurma bir depo atamak yanlış bir kesinlik yaratır. Bu
-- migration SADECE ürünün kendi "Varsayılan Depo" (default_warehouse_id) alanı TANIMLI olan
-- satırları (92 satırdan 35'i) - gerçek, önceden var olan bir yapılandırma sinyaline dayanarak -
-- o depoya düşürür; kalan 57 satır (default depo sinyali YOK) BİLİNÇLİ OLARAK dokunulmadan
-- bırakılır - bkz. PROGRESS.md/test.md STK-02 notu, bu kalan fark muhasebeci/depo sorumlusu
-- tarafından fiziksel sayımla manuel mutabakat gerektirir.
DO $$
DECLARE
    r RECORD;
BEGIN
    FOR r IN
        SELECT i.company_id, ii.product_id, p.default_warehouse_id AS warehouse_id,
               ii.quantity, ii.unit_cost, i.id AS invoice_id
        FROM invoice_items ii
        JOIN invoices i ON i.id = ii.invoice_id
        JOIN products p ON p.id = ii.product_id
        WHERE i.status = 'APPROVED' AND i.warehouse_id IS NULL AND p.default_warehouse_id IS NOT NULL
    LOOP
        INSERT INTO warehouse_stock (company_id, product_id, warehouse_id, quantity, qty_reserved, updated_at)
        VALUES (r.company_id, r.product_id, r.warehouse_id, -r.quantity, 0, now())
        ON CONFLICT (company_id, product_id, warehouse_id)
        DO UPDATE SET quantity = warehouse_stock.quantity - r.quantity, updated_at = now();

        INSERT INTO stock_movements (company_id, product_id, warehouse_id, movement_type, source_document_id, quantity_in, quantity_out, unit_cost, movement_date)
        VALUES (r.company_id, r.product_id, r.warehouse_id, 'MANUEL', r.invoice_id, 0, r.quantity, r.unit_cost, now());
    END LOOP;
END $$;
