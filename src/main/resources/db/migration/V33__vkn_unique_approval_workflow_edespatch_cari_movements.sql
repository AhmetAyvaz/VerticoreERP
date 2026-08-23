-- bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
-- prompt. Idempotent (IF NOT EXISTS / WHERE NOT EXISTS) - gerçek geliştirme veritabanına da
-- uygulanacağı için (bkz. CLAUDE.md standing auto-deploy).

-- =====================================================================================
-- 1. Cari Kart Unique VKN/TCKN Kısıtı (bölüm 1) - '1111111111'/'2222222222' şablonları ve
-- boş/NULL değerler kısıtın DIŞINDA (partial unique index); silinmiş (is_deleted) kartlar da
-- kısıt dışı (aksi halde silinmiş bir kartın VKN'si yeni bir kart için sonsuza dek bloklanır).
-- =====================================================================================
-- Mevcut veride (gerçek geliştirme DB'sinde bulunan) kısıtla ÇAKIŞAN mükerrer VKN'ler varsa
-- - EN ESKİ (id'si en küçük) kayıt "asıl" kabul edilir, sonraki mükerrer kayıtlardan VKN'si
-- NULL'a çekilir (kayıt SİLİNMEZ, yalnızca çakışan VKN temizlenir - kullanıcı ilgili kartı
-- Kurulum'dan inceleyip gerekirse doğru VKN'yi elle yeniden girebilir).
WITH duplicates AS (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY company_id, tax_number ORDER BY id) AS rn
    FROM customers
    WHERE is_deleted = FALSE AND tax_number IS NOT NULL AND tax_number <> ''
      AND tax_number NOT IN ('1111111111', '2222222222')
)
UPDATE customers SET tax_number = NULL WHERE id IN (SELECT id FROM duplicates WHERE rn > 1);

WITH duplicates AS (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY company_id, tax_number ORDER BY id) AS rn
    FROM suppliers
    WHERE is_deleted = FALSE AND tax_number IS NOT NULL AND tax_number <> ''
      AND tax_number NOT IN ('1111111111', '2222222222')
)
UPDATE suppliers SET tax_number = NULL WHERE id IN (SELECT id FROM duplicates WHERE rn > 1);

CREATE UNIQUE INDEX IF NOT EXISTS uq_customers_company_tax_number
    ON customers (company_id, tax_number)
    WHERE is_deleted = FALSE AND tax_number IS NOT NULL AND tax_number <> ''
      AND tax_number NOT IN ('1111111111', '2222222222');

CREATE UNIQUE INDEX IF NOT EXISTS uq_suppliers_company_tax_number
    ON suppliers (company_id, tax_number)
    WHERE is_deleted = FALSE AND tax_number IS NOT NULL AND tax_number <> ''
      AND tax_number NOT IN ('1111111111', '2222222222');

-- =====================================================================================
-- 2. Fatura Statü Makinesi (bölüm 11) - DocumentStatus'e PENDING_APPROVAL eklenmesi
-- (Java enum, DB kolonu zaten VARCHAR - şema değişikliği gerekmiyor); Reddet gerekçesi.
-- =====================================================================================
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS approval_rejection_reason TEXT;
ALTER TABLE purchase_invoices ADD COLUMN IF NOT EXISTS approval_rejection_reason TEXT;

-- =====================================================================================
-- 3. e-İrsaliye Statü Makinesi (bölüm 12/13) - DeliveryNote'un mevcut `status`u (OPEN/
-- INVOICED/CANCELLED, "faturalaştırıldı mı" ekseni) İLE KARIŞTIRILMASIN: `approval_status`
-- (Taslak/Onay Bekliyor/Onaylandı - dahili onay akışı) ve `edespatch_status` (NONE/PENDING/
-- ACCEPTED/PARTIALLY_ACCEPTED/REJECTED - GİB+alıcı yanıtı simülasyonu, Invoice'un
-- efatura_status'uyla AYNI desen) YENİ, ORTOGONAL eksenlerdir (bkz. Invoice'un DocumentStatus
-- + EfaturaStatus ayrımıyla AYNI mimari ilke).
-- =====================================================================================
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS approval_status VARCHAR(20) NOT NULL DEFAULT 'APPROVED';
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS edespatch_status VARCHAR(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS approval_rejection_reason TEXT;

ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS accepted_quantity DECIMAL(18,3);
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS rejected_quantity DECIMAL(18,3);
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(255);

-- =====================================================================================
-- 4. Kısmi Kabul / Karantina Stoğu (bölüm 12) - bkz. PROGRESS.md Faz 2 listesi: bu projede
-- HENÜZ depo-bazlı gerçek stok bakiyesi YOK (`products.current_stock` şirket geneli TEK bir
-- sayı) - bu nedenle literal "Karantina Deposu" (ayrı bir depo + kendi stok bakiyesi) bu
-- görev kapsamında İNŞA EDİLEMEZ (per-depo stok mimarisi büyük, ayrı bir ön koşul gerektirir,
-- Faz 2'de zaten planlı). Bunun yerine `current_stock`dan AYRI, satılamaz bir "Karantina
-- Stoğu" sayacı (`quarantine_stock`) eklenir - reddedilen/kısmi kabulde eksik çıkan miktarlar
-- SATILABİLİR stoğa DEĞİL bu sayaca yazılır (bkz. PROGRESS.md'deki şeffaf kapsam notu).
-- =====================================================================================
ALTER TABLE products ADD COLUMN IF NOT EXISTS quarantine_stock DECIMAL(18,3) NOT NULL DEFAULT 0;

-- =====================================================================================
-- 5. cari_movements (bölüm 10) - Manuel Yevmiye Fişi'nde bir Cari Kart (120/320 alt hesabı)
-- seçilip fiş POSTED olduğunda, cari bakiyeyi DOĞRUDAN EZMEK yerine bu tabloya bir hareket
-- satırı yazılır; bakiye bu görev kapsamında MANUEL fiş kaynaklı hareketlerin (source_type=
-- 'JOURNAL_ENTRY') kümülatif etkisiyle güncellenir (bkz. CariMovementService).
-- =====================================================================================
CREATE TABLE IF NOT EXISTS cari_movements (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    party_type VARCHAR(10) NOT NULL,
    party_id BIGINT NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    source_id BIGINT,
    movement_date DATE NOT NULL,
    debit DECIMAL(18,2) NOT NULL DEFAULT 0,
    credit DECIMAL(18,2) NOT NULL DEFAULT 0,
    description TEXT,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_cari_movements_party ON cari_movements (company_id, party_type, party_id);
CREATE INDEX IF NOT EXISTS idx_cari_movements_source ON cari_movements (source_type, source_id);
