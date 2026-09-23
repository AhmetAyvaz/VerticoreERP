-- =====================================================================
-- madde 242 kapanis plani adim 3 (test.md SIS-04): kullaniciya yalnizca OZEL (is_system=false) rol
-- atandiginda users.role sessizce SATIS_PERSONELI yaziliyordu -> kullanici admin'in secmedigi
-- "Satis Personeli" eski (role_module_permissions) yetkilerini de kazaniyordu. Yeni kural
-- (UserService#primaryLegacyRole): atanan SISTEM rollerinin en yetkilisi, yoksa STANDARD.
--
-- Mevcut veri ayni kurala gore yeniden hesaplanir. Guvenlik: ADMIN satirlari ASLA dusurulmez
-- (sirketin yoneticisiz kalma riski) - yalnizca rol atamasi olan, ADMIN olmayan kullanicilar.
-- =====================================================================

UPDATE users u
SET role = COALESCE(
        (SELECT r.code
         FROM user_role_assignments a
         JOIN roles r ON r.id = a.role_id
         WHERE a.user_id = u.id
           AND r.is_system
           AND r.code IN ('ADMIN', 'MANAGER', 'MUHASEBECI', 'SATIS_PERSONELI', 'DEPO_SORUMLUSU', 'KASIYER',
                          'SOFOR_SAHA_SATIS')
         ORDER BY array_position(ARRAY['ADMIN', 'MANAGER', 'MUHASEBECI', 'SATIS_PERSONELI', 'DEPO_SORUMLUSU',
                                       'KASIYER', 'SOFOR_SAHA_SATIS']::varchar[], r.code)
         LIMIT 1),
        'STANDARD')
WHERE u.role <> 'ADMIN'
  AND EXISTS (SELECT 1 FROM user_role_assignments a WHERE a.user_id = u.id);
