-- bkz. PROGRESS madde 200 (Bug 3) - madde 179'un TEK global "opening balance" (sayım
-- OLUŞTURULDUĞU andaki dondurma) referansı, gerçek stok hareketi fiziksel taramadan ÖNCE
-- olduğunda yanlış fark üretiyordu. Her okutma/ayarlama/silme olayı artık KENDİ anındaki
-- gerçek depo bakiyesini de taşır - approve() artık ürün başına EN SON olayın yakaladığı
-- bu değeri referans alır (nullable: bu migration'dan ÖNCE başlamış sayımların eski
-- satırlarında NULL kalır, approve() bu durumda eski opening-balance davranışına düşer).
ALTER TABLE stock_counting_items ADD COLUMN system_quantity_at_event NUMERIC(18,3);
