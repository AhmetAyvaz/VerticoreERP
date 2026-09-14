-- bkz. PROGRESS madde 190 - canlı bulgu: "Depo Transfer Fişi" (StockTransferService - StockVoucher'ın
-- TRANSFER tipinden AYRI, paralel bir özellik) lot takipli üründe stock_lots'a hiç dokunmuyordu;
-- hangi partinin taşındığını hatırlamak için (iptalde AYNI partiyi geri almak üzere) bu alan gerekir.
ALTER TABLE stock_transfer_items ADD COLUMN lot_no VARCHAR(60);
ALTER TABLE stock_transfer_items ADD COLUMN expiry_date DATE;
