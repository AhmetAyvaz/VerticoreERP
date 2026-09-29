-- bkz. ISLETME_KURULUM_BULGULARI.md - Logo/Netsis/Uyumsoft araştırması: şirket kurulumunda
-- şirket türü, KEP adresi, Mali Mühür/e-İmza durumu bilgisi eksikti. En kritik olanı legal_type -
-- Kurumlar Vergisi (sabit oran) yalnızca sermaye şirketi (LIMITED/ANONIM/KOLEKTIF) için geçerlidir;
-- ŞAHIS firması Gelir Vergisi'ne (artan oranlı) tabidir. Varsayılan LIMITED - mevcut şirketlerin
-- hiçbiri hatalı sınıflandırılmasın diye en yaygın senaryo seçildi, gerçek değeri Şirket Profili'nden
-- düzeltilmelidir.
ALTER TABLE companies ADD COLUMN IF NOT EXISTS legal_type VARCHAR(20) NOT NULL DEFAULT 'LIMITED';
ALTER TABLE companies ADD COLUMN IF NOT EXISTS kep_address VARCHAR(150);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS has_mali_muhur BOOLEAN NOT NULL DEFAULT false;
