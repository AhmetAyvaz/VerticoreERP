-- bkz. PROGRESS madde 168 - canlı bulgu (kullanıcı): staging (Mal Kabul/Sevkiyat) açık depoda
-- lot/seri/SKT takibi tamamen kayboluyordu (WMS modülü hiç lot alanı taşımıyordu). İrsaliye/
-- Fatura/Stok Fişi kaleminden taşınan lot bilgisi artık WMS taslağında saklanır ve GERÇEK
-- hareket anında (Mal Kabul tamamlama / Sevkiyat) StockLotService'e uygulanır.

ALTER TABLE wms_inbound_items
    ADD COLUMN lot_no VARCHAR(60),
    ADD COLUMN serial_no VARCHAR(60),
    ADD COLUMN production_date DATE,
    ADD COLUMN expiry_date DATE,
    ADD COLUMN supplier_batch_ref VARCHAR(60);

ALTER TABLE wms_outbound_items
    ADD COLUMN lot_no VARCHAR(60),
    ADD COLUMN serial_no VARCHAR(60),
    ADD COLUMN expiry_date DATE;
