-- bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master promptu +
-- "ERP SİSTEM BÜTÜNLÜĞÜ VE VERİ BÜTÜNLÜĞÜ DENETİMİ" (read-only audit) bulgusu "Ek bulgu -
-- Tedarikçi Risk Limiti Tamamen Dekoratif": suppliers.credit_limit ("Risk Limiti / Teminat")
-- Musteri.riskLimit'in aksine hiçbir yerde (satın alma faturası onayında) gerçekten
-- uygulanmıyordu - yalnızca DataGrid'de görüntüleniyordu. Kullanıcı kararıyla (bağlamak yerine)
-- KALDIRILDI: sahte bir güvence vermek yerine alan tamamen çıkarıldı (bkz. Supplier.java,
-- SupplierDto.java, SupplierController.java, SupplierAgingRowDto.java, ilgili frontend
-- değişiklikleri - aynı commit).

ALTER TABLE suppliers DROP COLUMN IF EXISTS credit_limit;

-- "Alan Ayarları" (field_definitions) ekranındaki karşılık gelen kayıt da soft-delete edilir
-- (field_definitions tablosunun kendi konvansiyonu - hard DELETE değil, bkz. is_deleted).
UPDATE field_definitions
SET is_deleted = true
WHERE screen_key = 'purchases.suppliers.form' AND field_key = 'credit_limit';
