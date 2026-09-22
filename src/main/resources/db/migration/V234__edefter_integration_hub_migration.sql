-- =====================================================================
-- Kullanici talebi: "e-imza entegrasyonunu Entegrasyonlar sayfasindan yonetelim, Sistem Kontrol
-- Paneli'nde veri tekrari olmasin". e-Defter imza/gonderim yapilandirmasi (saglayici secimi, uc
-- noktalar, zaman asimi, ortam) artik system_parameters DEGIL, integration_configs
-- (IntegrationCategory.EDEFTER, EdefterIntegratorProviderHandler) uzerinden yonetiliyor.
--
-- (1) Su ana kadar hicbir ortamda (yerel/production) bu parametrelerin GERCEK bir deger tasidigi
--     dogrulanmisti (EDEFTER_SIGN_PROVIDER=NOT_CONFIGURED, EDEFTER_SUBMIT_PROVIDER=NOT_CONFIGURED
--     - hicbir sirket gercekten yapilandirmamisti), bu yuzden kayip veri riski YOK.
-- (2) edefter_secrets tablosu (INTEGRATOR_SIGNING_TOKEN/INTEGRATOR_SUBMISSION_TOKEN icin AES-256-
--     GCM sifreli kasa) artik kullanilmiyor - bu sirlar artik integration_configs.credentials_json
--     icinde (ayni SecretCodec sifrelemesiyle) tutuluyor. Bu tabloyu YAZAN/OKUYAN hicbir kod
--     kalmadi (EdefterSecretService/EdefterSecret/EdefterSecretRepository de kaldirildi).
-- =====================================================================

DELETE FROM system_parameters
WHERE param_key IN (
    'EDEFTER_ENVIRONMENT', 'EDEFTER_SIGN_ENDPOINT', 'EDEFTER_SIGN_PROVIDER', 'EDEFTER_SIGN_TIMEOUT_MS',
    'EDEFTER_STATUS_ENDPOINT', 'EDEFTER_SUBMIT_ENDPOINT', 'EDEFTER_SUBMIT_MAX_RETRY',
    'EDEFTER_SUBMIT_PROVIDER', 'EDEFTER_TIMESTAMP_ENDPOINT'
);

DROP TABLE IF EXISTS edefter_secrets;
