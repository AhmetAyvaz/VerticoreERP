-- =====================================================================
-- İRSALİYE, FATURA VE YEVMİYE FİŞİ UX/UI REFACTORING, CROSS-NAVIGATION
-- VE STATÜ BAZLI İZİN YÖNETİMİ (bkz. GÖREV, madde 48).
-- =====================================================================

-- =====================================================================
-- A. Sevk İrsaliyesi - eksik lojistik alan (bkz. GÖREV bölüm 3). `vehicle_plate`/
-- `carrier_tax_number` zaten vardı (V18); Şoför Adı/Soyadı hiç yoktu.
-- =====================================================================
ALTER TABLE delivery_notes ADD COLUMN driver_name VARCHAR(150);

-- =====================================================================
-- B. Fatura - İrsaliye Tarihi (bkz. GÖREV bölüm 4, "[ ] İrsaliye Bilgisi Ekle"
-- toggle'i). `waybill_number` zaten vardı (V11); tarihi hiç yoktu.
-- =====================================================================
ALTER TABLE invoices ADD COLUMN waybill_date DATE;
ALTER TABLE purchase_invoices ADD COLUMN waybill_date DATE;

-- =====================================================================
-- C. Yevmiye Fişi - Ters Kayıt (Storno) izlenebilirliği (bkz. GÖREV bölüm 5.C).
-- Fatura kaynaklı otomatik storno (madde 46) ZATEN vardı ama bu ilişkiyi
-- işaretlemiyordu; bu görevle eklenen YENİ manuel "Ters Kayıt" aksiyonu için
-- de kullanılır - bir fişin BAŞKA bir fişin stornosu olduğunu izler (çift
-- storno'yu engellemek ve Detay ekranında "Bu fişin ters kaydı: YEV-..." bilgisini
-- göstermek için).
-- =====================================================================
ALTER TABLE journal_entries ADD COLUMN reversal_of_entry_id BIGINT;
