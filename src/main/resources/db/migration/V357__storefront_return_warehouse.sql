-- bkz. PROGRESS.md Faz T / T10 - vitrin iadesi önce iade deposuna girer; kontrol sonrası ana depoya Stok Transferi yapılır.
ALTER TABLE storefronts ADD COLUMN return_warehouse_id BIGINT;
