-- bkz. PROGRESS.md Faz T / T1 - pazaryeri kapsamdan çıkarıldı (kod, ekran ve tablolar). Revizyon sonra yeniden ele alınacak.
-- Satış siparişlerindeki source_channel = 'MARKETPLACE' ve ona bağlı kanal siparişi kayıtları geçmiş belge olarak KALIR.
DELETE FROM integration_configs WHERE category = 'MARKETPLACE';
DELETE FROM channel_orders WHERE source_channel = 'MARKETPLACE' AND sales_order_id IS NULL;
DELETE FROM numerators WHERE object_type = 'CHANNEL_ORDER_MARKETPLACE';
DROP TABLE IF EXISTS marketplace_sync_queue;
DROP TABLE IF EXISTS marketplace_listings;
DROP TABLE IF EXISTS marketplace_settings;
