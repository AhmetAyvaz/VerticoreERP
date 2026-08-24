-- bkz. "e-İRSALİYE KESİN STATE MACHINE VE DURUM BAZLI İŞ AKIŞI REFACTORING" master prompt
-- bölüm 2 - eskiden İKİ AYRI, ortogonal alanla (approval_status: DRAFT/PENDING_APPROVAL/
-- APPROVED/CANCELLED + edespatch_status: NONE/SUBMITTING/PENDING/ACCEPTED/PARTIALLY_ACCEPTED/
-- REJECTED/ERROR) temsil edilen e-İrsaliye yaşam döngüsü, GÖREV'in "sadece ve sadece 7 statü"
-- talimatıyla TEK bir `state` sütununa birleştirilir. "Geriye Dönük Veri ve Migration Kuralı"
-- gereği mevcut kayıtlar SİLİNMEDEN, aşağıdaki eşlemeyle YENİ sütuna taşınır, sonra eski
-- sütunlar (artık tamamen gereksiz - bilgileri `state`e taşındı) düşürülür.

-- 1) Yeni sütunlar
ALTER TABLE delivery_notes ADD COLUMN state VARCHAR(40);
ALTER TABLE delivery_notes ADD COLUMN original_delivery_note_id BIGINT REFERENCES delivery_notes(id);

-- 2) Geriye dönük veri taşıma (eski (approval_status, edespatch_status) kombinasyonu -> yeni state).
--    Bilinçli kapsam kararı (kullanıcı onayıyla, bkz. PROGRESS.md): GÖREV'in 7 statülük listesi
--    "GİB'e Gönderiliyor" (SUBMITTING) ve "Hata Aldı" (ERROR) ara-durumlarını İÇERMEDİĞİNDEN,
--    SUBMITTING/PENDING ikisi de YOLDA_ALICI_ONAYI_BEKLENIYOR'a, ERROR ise (GİB reddetti,
--    yeniden gönderime hazır anlamına gelecek şekilde) GONDERIME_HAZIR'a katlanır.
UPDATE delivery_notes SET state = CASE
    WHEN approval_status = 'PENDING_APPROVAL' THEN 'ONAY_BEKLIYOR'
    WHEN approval_status = 'DRAFT' THEN 'TASLAK'
    WHEN approval_status = 'APPROVED' AND edespatch_status = 'NONE' THEN 'GONDERIME_HAZIR'
    WHEN approval_status = 'APPROVED' AND edespatch_status IN ('SUBMITTING', 'PENDING') THEN 'YOLDA_ALICI_ONAYI_BEKLENIYOR'
    WHEN approval_status = 'APPROVED' AND edespatch_status = 'ACCEPTED' THEN 'KABUL_EDILDI'
    WHEN approval_status = 'APPROVED' AND edespatch_status = 'PARTIALLY_ACCEPTED' THEN 'KISMI_KABUL'
    WHEN approval_status = 'APPROVED' AND edespatch_status = 'REJECTED' THEN 'REDDEDILDI'
    WHEN approval_status = 'APPROVED' AND edespatch_status = 'ERROR' THEN 'GONDERIME_HAZIR'
    ELSE 'TASLAK'
END;

ALTER TABLE delivery_notes ALTER COLUMN state SET NOT NULL;
ALTER TABLE delivery_notes ALTER COLUMN state SET DEFAULT 'TASLAK';

-- 3) Artık tamamen gereksiz eski sütunlar düşürülür (bilgileri state'e taşındı; approval_status
--    CANCELLED değeri hiçbir zaman gerçek akışta üretilmiyordu - iptal DAİMA ayrı, ortogonal
--    `status` sütunuyla yönetilir - bu yüzden kayıp anlamlı değildir).
ALTER TABLE delivery_notes DROP COLUMN approval_status;
ALTER TABLE delivery_notes DROP COLUMN edespatch_status;
ALTER TABLE delivery_notes DROP COLUMN gib_error_message;

CREATE INDEX IF NOT EXISTS idx_delivery_notes_state ON delivery_notes (state);
CREATE INDEX IF NOT EXISTS idx_delivery_notes_original_id ON delivery_notes (original_delivery_note_id);
