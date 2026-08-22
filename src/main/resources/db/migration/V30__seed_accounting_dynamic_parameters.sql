-- =====================================================================
-- PHASE 9 (Muhasebe Altyapısı) — GÖREV'in "Dynamic Accounting Settings" fazı.
-- PHASE 1/3/5'te zaten OKUNAN (SystemParameterService.getString/getBoolean ile)
-- ama şu ana kadar system_parameters tablosunda HİÇ görünür/düzenlenebilir bir
-- satırı OLMAYAN 4 parametreyi, V6'daki AYNI seed deseniyle (tek-şirket,
-- ON CONFLICT DO NOTHING) ekler. Bu satırlar olmadan bu 4 parametre yalnızca
-- `psql` ile elle INSERT edilerek erişilebiliyordu (bkz. bu oturumun PHASE 3/5
-- test doğrulamaları) - artık mevcut GENEL AMAÇLI Kurulum ekranı (bkz.
-- SettingsPage.tsx, TÜM modüller için ZATEN var olan "Genel Ayarlar" bölümü,
-- module=ACCOUNTING filtresiyle /accounting/settings altında) üzerinden
-- görülebilir/düzenlenebilir hale gelir - PHASE 9 için AYRI bir yönetim
-- ekranı YAZILMASINA gerek YOKTUR (bkz. AGENT_PROGRESS.md).
--
-- Değerler, kodun ZATEN kullandığı fallback varsayılanlarla BİREBİR AYNIDIR
-- (bkz. JournalEntryController/AccountingReportController) - bu yüzden bu
-- migration hiçbir şirketin GÜNCEL davranışını DEĞİŞTİRMEZ, yalnızca daha
-- önce görünmez olan bir ayarı GÖRÜNÜR/DÜZENLENEBİLİR kılar.
-- =====================================================================

INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description, is_active_logic) VALUES
    (1, 'ACCT_LOCK_DATE', '', 'STRING', 'ACCOUNTING',
     'Muhasebe kilit tarihi (YYYY-AA-GG) - bu tarihte veya oncesinde tarihli fis girilemez/degistirilemez/postalanamaz. Bos birakilirsa kilit UYGULANMAZ.', true),
    (1, 'ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY', 'false', 'BOOLEAN', 'ACCOUNTING',
     'Grup/Sinif/Ana Hesap (Alt Hesap OLMAYAN) kodlarina dogrudan fis satiri yazilabilsin mi? Varsayilan: hayir (yalnizca Alt Hesap).', true),
    (1, 'ACCT_ALLOW_UNBALANCED_JOURNAL', 'false', 'BOOLEAN', 'ACCOUNTING',
     'Borc=Alacak denklik kontrolu gevsetilsin mi (dengesiz fis kaydina izin verilsin mi)? Varsayilan: hayir (sikica zorunlu).', true),
    (1, 'ACCT_AUTO_PROFIT_LOSS_TRANSFER', 'true', 'BOOLEAN', 'ACCOUNTING',
     'Bilanconun Ozkaynaklar bolumunde, gercek bir KAPANIS fisi henuz yoksa Donem Net Kari/Zarari Gelir Tablosundan dinamik olarak hesaplanip gosterilsin mi?', true)
ON CONFLICT (company_id, param_key) DO NOTHING;
