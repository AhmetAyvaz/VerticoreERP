-- bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt - madde 87'de kurulan sayım
-- mimarisini Çoklu Personel (Multi-User), Kör/Açık Sayım Modu, Duraklatma/Devam Etme ile
-- genişletir.
ALTER TABLE stock_countings ADD COLUMN is_blind_counting BOOLEAN NOT NULL DEFAULT true;
ALTER TABLE stock_countings ADD COLUMN description TEXT;

-- bkz. StockCountingStatus.java - V51'in DEFAULT 'DRAFT' değeri artık DEĞİŞTİRİLMİŞ enum
-- adlarıyla (SAYIMDA/DURDURULDU/ONAY_BEKLIYOR/TAMAMLANDI) UYUŞMUYOR. Uygulama KATMANI zaten
-- her INSERT'te status'u AÇIKÇA set ettiğinden (bkz. StockCountingService#create) bu DB
-- varsayılanı fiilen HİÇ kullanılmaz - ama eski/geçersiz bir enum adını taşıması yine de bir
-- veri kalitesi riski (ör. gelecekte ham bir SQL INSERT'i yanıltabilir) olduğundan düzeltildi.
ALTER TABLE stock_countings ALTER COLUMN status SET DEFAULT 'SAYIMDA';

-- KRİTİK - gerçek veri düzeltmesi: madde 87'nin doğrulama sürecinde GERÇEK `serp` veritabanına
-- (izole test ortamına DEĞİL) kazara 2 satır yazılmış olduğu bulundu (id=1 DRAFT, id=2
-- CANCELLED) - bunlar `StockCountingStatus` enum'u yeniden adlandırıldıktan sonra JPA
-- tarafından OKUNAMAZ hale gelip `GET /api/inventory/counting` uçlarını (id'siz veya id'li)
-- 500'e düşürürdü (izole ortamda GERÇEKTEN tetiklendi, bkz. PROGRESS.md). Eski/yeni değer
-- eşlemesi: DRAFT->SAYIMDA, COMPLETED->ONAY_BEKLIYOR, APPROVED->TAMAMLANDI (CANCELLED zaten
-- aynı adla kalıyor, dokunulmadı).
UPDATE stock_countings SET status = 'SAYIMDA' WHERE status = 'DRAFT';
UPDATE stock_countings SET status = 'ONAY_BEKLIYOR' WHERE status = 'COMPLETED';
UPDATE stock_countings SET status = 'TAMAMLANDI' WHERE status = 'APPROVED';

-- "Eşzamanlı Sayım & Konsolidasyon (Multi-User Guard)" - madde 87'nin `stock_counting_lines`i
-- (bir sayımda ürün başına TEK satır, miktar yerinde artırılıyordu) BİLİNÇLİ olarak
-- `stock_counting_items`e (GÖREV'in kendi tablo adı) çevrildi: artık HER okutma/ayarlama
-- KENDİ satırını (user_id + scanned_at ile) EKLER, hiçbir satır GÜNCELLENMEZ/ÜZERİNE
-- YAZILMAZ (append-only). Bu, aynı ürünü AYNI ANDA okutan iki farklı cihazın klasik "oku-
-- değiştir-yaz" yarış durumuyla birbirinin artışını KAYBETMESİNİ yapısal olarak İMKANSIZ
-- kılar (bkz. StockCountingService javadoc'u) - GÖREV'in "birden fazla cihaz/personel
-- bağlanabilir" gereksinimi bu satırın GERÇEK nedeni. Konsolide toplam (ürün başına) ve
-- personel bazlı kırılım İKİSİ de bu tablo üzerinde SUM()/GROUP BY ile TÜRETİLİR, ayrıca
-- saklanmaz. Madde 87'de bu tabloda hiç GERÇEK veri birikmediğinden (yalnızca izole test
-- ortamlarında kullanıldı) güvenle DROP edilip yeniden oluşturuldu.
DROP TABLE IF EXISTS stock_counting_lines;

CREATE TABLE stock_counting_items (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    stock_counting_id BIGINT NOT NULL REFERENCES stock_countings (id),
    product_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    barcode VARCHAR(50),
    -- Pozitif (okutma/+1) veya negatif (-1/satır sıfırlama) olabilir - konsolide toplam
    -- SUM(quantity)'dir (bkz. sınıf yorumu).
    quantity NUMERIC(18, 3) NOT NULL,
    scanned_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_stock_counting_items_counting ON stock_counting_items (stock_counting_id);
CREATE INDEX idx_stock_counting_items_counting_product ON stock_counting_items (stock_counting_id, product_id);

-- "Snapshot ve Dondurma Mimarisi" - madde 87'de dondurulan sistem stoğu tek-satırlı
-- `stock_counting_lines.system_quantity` kolonuydu (satır zaten ürün başına TEKTİ, ayrı bir
-- tabloya normalize etmek gereksizdi). Artık sayım verisi ÇOK satırlı (append-only) bir günlük
-- olduğundan, dondurulan sistem stoğunun KENDİ, ürün başına TEK satırlı bir yuvası GERÇEKTEN
-- gerekli hale geldi - bkz. StockCountingService#complete.
CREATE TABLE stock_counting_snapshots (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    stock_counting_id BIGINT NOT NULL REFERENCES stock_countings (id),
    product_id BIGINT NOT NULL,
    system_quantity NUMERIC(18, 3) NOT NULL,
    frozen_at TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (stock_counting_id, product_id)
);
