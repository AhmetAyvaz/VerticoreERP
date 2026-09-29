-- bkz. ISLETME_KURULUM_BULGULARI.md madde 13 - sistem referans şirketinin (697, provisioning'in
-- klon kaynağı) hesap planına başka firmaya ait cari/banka alt hesabı sızması. Önceki temizlik
-- (V302/V303) TEK SEFERLİK ve klon-anı filtreliydi (blacklist regex); biri ileride 697'yi tekrar
-- canlı bir şirketten yeniden türetirse veya yeni bir kod yolu bu hesapları oluşturursa sızıntı
-- GERİ GELİR. Bu tetikleyici, hangi Java yolundan gelirse gelsin (PartyAccountProvisioner,
-- manuel ekleme, ileride yazılacak bir migration) DB SEVİYESİNDE kalıcı olarak engeller - bkz.
-- V46/V94'teki AYNI ilke (kritik değişmezlik DB tetikleyicisiyle korunur, Java'ya güvenilmez).
-- .01 (jenerik örnek alt hesap) İSTİSNADIR - standart TDHP planının bir parçasıdır, gerçek bir
-- cari/banka kaydı DEĞİLDİR.
CREATE OR REPLACE FUNCTION prevent_system_reference_cari_leak() RETURNS trigger AS $$
BEGIN
    IF NEW.account_code ~ '^(120|320|100|102)\.[0-9]+$'
       AND NEW.account_code !~ '^(120|320|100|102)\.01$'
       AND EXISTS (SELECT 1 FROM companies WHERE id = NEW.company_id AND is_system_reference = true) THEN
        RAISE EXCEPTION 'Sistem referans şirketinde cari/banka alt hesabı açılamaz: %', NEW.account_code;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_prevent_system_reference_cari_leak ON chart_of_accounts;
CREATE TRIGGER trg_prevent_system_reference_cari_leak
    BEFORE INSERT OR UPDATE ON chart_of_accounts
    FOR EACH ROW EXECUTE FUNCTION prevent_system_reference_cari_leak();
