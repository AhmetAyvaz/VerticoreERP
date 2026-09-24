# Strix — Güvenlik ve Kod Kalitesi Kuralları

Her değişiklikte uygulanır; ihlal eden kod yazılmaz, mevcut ihlal görülürse raporlanır.

## OWASP Top 10
- **A01 Erişim kontrolü:** Her yeni REST/GraphQL ucu `PermissionCatalog`'a eklenir
  (`RbacCatalogCoverageTest` geçmeli). `company_id` filtresi olmadan veri okunmaz/yazılmaz.
- **A02 Kriptografi:** Sırlar `SecretCrypto`/`SecretCodec` ile şifrelenir; şifreler BCrypt;
  kendi kripto algoritması yazılmaz.
- **A03 Enjeksiyon:** SQL'de yalnızca parametreli sorgu (JPA, `@Param`, `?`). Kullanıcı girdisi
  ile string birleştirerek SQL/JPQL/native sorgu kurulmaz. XML üretiminde/ayrıştırmasında XXE kapalı.
- **A04 Güvensiz tasarım:** Girdi sunucuda doğrulanır (Bean Validation); istemci doğrulamasına güvenilmez.
- **A05 Yanlış yapılandırma:** Üretimde debug/stack trace açığa çıkmaz; CORS `*` kullanılmaz.
- **A06 Bileşenler:** Yeni bağımlılık eklemeden önce gerekçe; bilinen zafiyetli sürüm kullanılmaz.
- **A07 Kimlik doğrulama:** JWT süre/imza kontrolü atlanmaz; parola politikası (`PasswordPolicyService`) delinmez.
- **A08 Bütünlük:** Kilitli/onaylı belge ve e-Defter içeriği elle düzenlenmez; düzeltme = ters kayıt/Correction Case.
- **A09 Loglama:** İşlem denetim izine yazılır; log'a parola, token, kimlik bilgisi, TCKN/IBAN düz metin basılmaz.
- **A10 SSRF:** Kullanıcı kaynaklı URL'ye sunucudan istek atılmadan önce izinli host doğrulaması yapılır.

## Sır yönetimi
- Kaynak koda, testlere, migration'lara, `.md` dosyalarına API anahtarı, parola, token, özel anahtar **yazılmaz**.
- Sırlar ortam değişkeni veya Entegrasyon Merkezi (şifreli `credentials_json`) üzerinden okunur.
- `.env`, `*.pem`, `*.p12`, `*.jks` commit edilmez. API yanıtlarında sırlar `***` maskeli döner.

## Finansal doğruluk
- Para/oran/miktar için **`BigDecimal`** (DB'de `NUMERIC`); `float`/`double` kullanılmaz.
- `BigDecimal` oluştururken `new BigDecimal(double)` değil `String`/`valueOf`; `equals` yerine `compareTo`.
- Bölmede ölçek ve `RoundingMode` açıkça verilir (`BigDecimals` yardımcısını kullan).
- Yevmiye kayıtlarında borç = alacak zorunludur; tutarlar sunucuda yeniden hesaplanır.
- Frontend'de tutarlar sayıya çevrilip toplanmaz; sunucu hesabı esas alınır.

## Kod kalitesi
- Silme sonrası aynı anahtarla yeniden kayıtta `flush()` çağır (bilinen tekil kısıt hatası).
- Yakalanan istisna yutulmaz; anlamlı hata mesajıyla `BusinessRuleViolationException` vb. fırlatılır.
- Yeni davranışa entegrasyon testi yaz; yalnızca yeni kırılan testler regresyon sayılır.
