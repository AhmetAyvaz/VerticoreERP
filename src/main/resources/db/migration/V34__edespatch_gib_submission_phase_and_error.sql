-- bkz. "SERP Yevmiye Fişi UI Revizyonu, Otomatik Açıklama Temizliği, e-İrsaliye State Machine
-- ve e-Dönüşüm Aksiyon Yönetimi Refactoring" master prompt bölüm 3 - e-İrsaliye state machine'i
-- 9 kesin duruma çıkarır: eskiden tek bir PENDING durumu hem "GİB'e Gönderiliyor" hem
-- "Yolda/Alıcı Onayı Bekleniyor" fazlarını temsil ediyordu; artık AYRI (SUBMITTING/PENDING),
-- ayrıca YENİ "Hata Aldı" (ERROR) terminal durumu için bir hata mesajı alanı eklenir.
--
-- edespatch_status kolonu zaten bir VARCHAR (@Enumerated(STRING), CHECK kısıtı YOK - bkz.
-- V33), bu yüzden yeni enum değerleri (SUBMITTING/ERROR) için ŞEMA değişikliği GEREKMEZ;
-- yalnızca yeni bir metin sütunu eklenir.
ALTER TABLE delivery_notes ADD COLUMN gib_error_message TEXT;
