-- bkz. test.md SEC-05 - E_INTEGRATION_WEBHOOK_SECRET seed degeri "SUPER-SECRET-KEY" (tahmin
-- edilebilir placeholder). e-Fatura webhook'u (permitAll) yalnizca bu sirra karsi dogrulama
-- yaptigindan, zayif sir e-Fatura DURUM MANIPULASYONU (spoofing) riski yaratir.
--
-- Placeholder'i hala kullanan (yani kendi entegratorunu yapilandirmamis) sirketlerde sir
-- guclu bir rastgele degerle degistirilir. Kendi degerini girmis sirketlere DOKUNULMAZ.
-- Gercek bir entegrator baglandiginda bu deger zaten Entegrasyon Yonetimi ekranindan
-- entegratorun panelindeki webhook secret ile ayni yapilir.

UPDATE system_parameters
SET param_value = replace(gen_random_uuid()::text, '-', '')
                  || replace(gen_random_uuid()::text, '-', ''),
    updated_at = now()
WHERE param_key = 'E_INTEGRATION_WEBHOOK_SECRET'
  AND param_value = 'SUPER-SECRET-KEY';
