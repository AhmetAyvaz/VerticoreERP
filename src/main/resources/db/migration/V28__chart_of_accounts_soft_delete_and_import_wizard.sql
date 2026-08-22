-- =====================================================================
-- MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI — PHASE 2
-- (TDHP Chart of Accounts Tree-Grid)
-- =====================================================================
-- bkz. GÖREV bölüm 15/21 - hesap silme (kullanımdaysa engellenir, aksi
-- halde soft-delete) ve Excel Import "RESET" modu (yalnızca güvenle
-- silinebilir/hareketsiz hesapları temizler) için gerçek bir is_deleted
-- kolonu gerekiyor - şimdiye kadar yalnızca is_active (aktif/pasif
-- durumu, silme ile KARIŞTIRILMASIN) vardı.
-- =====================================================================
ALTER TABLE chart_of_accounts ADD COLUMN is_deleted BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_chart_of_accounts_is_deleted ON chart_of_accounts(company_id, is_deleted);
