-- bkz. PROGRESS madde 185 - kit satırının iadesinde hangi bileşenin hangi lot/seri ile geri
-- yüklendiğini kaydedecek çalışma-zamanı seçim alanı (bkz. invoice_items/delivery_note_items'daki
-- aynı alan, madde 184).
ALTER TABLE credit_note_items ADD COLUMN component_serial_selections_json TEXT;
