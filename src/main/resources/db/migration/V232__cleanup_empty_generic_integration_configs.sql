-- =====================================================================
-- Kullanici bulgusu: "Entegrasyonlar" ekraninda hicbir zaman gercekten
-- yapilandirilmamis bir "e-Donusum Entegratoru (Genel)" (GENERIC) satiri
-- goruniyordu ve bu, Uyumsoft'a BAGLI oldugu izlenimini veriyordu.
--
-- Kok neden: V147 (E_INTEGRATION_* system_parameters -> integration_configs
-- tasinmasi) her sirket icin bir GENERIC satiri OLUSTURUYORDU - degerler
-- BOS olsa bile (is_active=false yapiyordu ama satiri YINE DE ekliyordu).
-- Bu satir hicbir kullanici eylemiyle olusmadi, gercek bir yapilandirma
-- degil - sadece bos bir "hayalet" kayit (bkz. IntegrationForm - required
-- alan bos birakilarak KAYDET edilemez, yani bu satir UI'dan asla
-- olusturulamazdi).
--
-- Bu migration, HALA tamamen bos olan (baseUrl bos + credentials_json yok)
-- GENERIC satirlarini siler - bir kullanicinin GERCEKTEN doldurdugu (baseUrl
-- dolu) hicbir satira DOKUNMAZ. integration_execution_logs bu satirlara
-- FK ON DELETE CASCADE ile bagli oldugundan (bkz. V146), ilgili "Entegrator
-- adresi girilmedi" log kayitlari da otomatik temizlenir.
-- =====================================================================

DELETE FROM integration_configs
WHERE provider_code = 'GENERIC'
  AND (credentials_json IS NULL OR credentials_json = '')
  AND (
    settings_json IS NULL
    OR settings_json = ''
    OR btrim(coalesce((settings_json::jsonb ->> 'baseUrl'), '')) = ''
  );
