-- bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): WMS Sevkiyat/Mal Kabul
-- Zemini (staging) açık depolarda, İrsaliye onayı fiziksel sevkiyat/kabul GERÇEKLEŞMEDEN ÖNCE
-- sipariş rezervasyonunu/qty_on_way'i koşulsuz çözüyordu (stok fazlası satış riski). Düzeltme,
-- rezervasyon çözümünü GERÇEK fiziksel WMS Sevkiyat/Mal Kabul anına taşır - bunun için WMS
-- kalemlerinin hangi Sipariş kalemine ait olduğunu bilmesi gerekir (DeliveryNoteItem.sourceOrderItemId
-- ile AYNI desen, WmsAutoDraftListener zaten bu bilgiye sahip, yalnızca taşınmıyordu).
ALTER TABLE wms_outbound_items ADD COLUMN source_order_item_id BIGINT;
ALTER TABLE wms_inbound_items ADD COLUMN source_order_item_id BIGINT;
