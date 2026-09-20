-- bkz. test.md STK-03 - INV_ALLOW_NEGATIVE_STOCK katalog varsayilani (InventoryParameters.java)
-- zaten WARN_AND_ALLOW, ancak V6/V133'te mevcut sirketler icin acikca 'ALLOW' satiri yazilmisti
-- ve V133'un "WHERE NOT EXISTS" korumasi bu satirlari hic guncellemedi - bu yuzden negatif stok
-- hicbir iz birakmadan (sessizce) olusabiliyordu. Kullanicinin karari: "izin ver ama iz birak"
-- (WARN_AND_ALLOW) - mevcut sirketlerin acikca 'ALLOW' olan satirlarini WARN_AND_ALLOW'a tasi.
UPDATE system_parameters
   SET param_value = 'WARN_AND_ALLOW'
 WHERE param_key = 'INV_ALLOW_NEGATIVE_STOCK'
   AND param_value = 'ALLOW';

-- bkz. test.md STK-03 - 12 depo-stok satirinin bir kismi HIC stock_movements kaydi olmadan
-- negatife dusmustu (StockMovementService disinda, gecmis test/veri kurgusu kaynakli - kod
-- tarafinda warehouse_stock'a yazan TEK yol StockMovementService, baska bir yazma yolu yok).
-- Izlenebilir bir hareket kaydi olmadigindan gercek degeri yeniden insa etmenin bir yolu yok;
-- guvenli/durust deger olarak sifirlaniyor. Hareket kaydi OLAN negatif satirlara DOKUNULMUYOR
-- (bkz. STK-01/02 depo-zorunlulugu + senkronizasyon calismasi bunlari ayrica ele alacak).
UPDATE warehouse_stock ws
   SET quantity = 0
 WHERE ws.quantity < 0
   AND NOT EXISTS (
        SELECT 1 FROM stock_movements sm
         WHERE sm.product_id = ws.product_id AND sm.warehouse_id = ws.warehouse_id);
