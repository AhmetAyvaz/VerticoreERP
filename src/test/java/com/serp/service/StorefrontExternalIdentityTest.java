package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.service.StorefrontAccountService.ConsentSubmission;
import com.serp.service.StorefrontAccountService.Registration;
import com.serp.service.StorefrontCatalogService.PageDto;
import com.serp.service.StorefrontConsentService.ClientInfo;
import com.serp.web.dto.StorefrontDto;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S3d - telefon doğrulama (SMS OTP, sahte SMS kapısı) ve Google ile giriş (sahte JWKS sunucusu, gerçek RS256 imza doğrulaması). */
@SpringBootTest
@Transactional
class StorefrontExternalIdentityTest {

    private static final Long COMPANY = 1L;
    private static final String CLIENT_ID = "123456789012-abcdefghij.apps.googleusercontent.com";
    private static final KeyPair KEY = generate();
    private static final KeyPair OTHER_KEY = generate();
    private static final HttpServer JWKS = startJwks();
    private static final List<String> SENT = new ArrayList<>();
    private static boolean smsWorks = true;

    @TestConfiguration
    static class FakeSms {
        @Bean
        @Primary
        SmsGateway capturingGateway() {
            return (companyId, phone, text) -> {
                if (smsWorks) {
                    SENT.add(phone + "|" + text);
                }
                return smsWorks;
            };
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("serp.storefront.google-jwks-url", () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/certs");
    }

    @Autowired StorefrontAccountService accounts;
    @Autowired StorefrontPhoneService phones;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService catalog;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    // ───────────────────────────── telefon OTP ─────────────────────────────

    @Test
    void phoneNumbersAreNormalizedToTurkishMobileOnly() {
        assertThat(StorefrontPhoneService.normalize("0532 123 45 67")).isEqualTo("905321234567");
        assertThat(StorefrontPhoneService.normalize("+90 (532) 123-45-67")).isEqualTo("905321234567");
        assertThat(StorefrontPhoneService.normalize("5321234567")).isEqualTo("905321234567");
        assertThatThrownBy(() -> StorefrontPhoneService.normalize("02121234567")).hasMessageContaining("cep telefonu");
        assertThatThrownBy(() -> StorefrontPhoneService.normalize("+1 202 555 0100")).hasMessageContaining("cep telefonu");
        assertThatThrownBy(() -> StorefrontPhoneService.normalize(null)).hasMessageContaining("cep telefonu");
    }

    @Test
    void otp_sendVerifyFlow_limitsAndNeverStoresThePlainCode() {
        smsWorks = true;
        SENT.clear();
        Long sf = storefront("B2C").getId();
        Registration reg = accounts.registerMember(COMPANY, sf, email(), "Mavi-Kedi-Yuruyor-91", "Telefon", null);
        accounts.verifyEmail(sf, reg.verificationToken());

        phones.sendCode(COMPANY, reg.accountId(), "0532 111 22 33", "Test Mağaza");
        assertThat(SENT).hasSize(1);
        assertThat(SENT.get(0)).startsWith("905321112233|").contains("Test Mağaza");
        String code = SENT.get(0).replaceAll(".*kodunuz: (\\d{6}).*", "$1");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_phone_otps WHERE code_hash = ? OR code_hash LIKE ?", Integer.class, code, "%" + code + "%")).isZero();
        assertThatThrownBy(() -> phones.sendCode(COMPANY, reg.accountId(), "0532 111 22 33", "T")).hasMessageContaining("saniye bekleyin");

        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < StorefrontPhoneService.MAX_ATTEMPTS; i++) {
            assertThatThrownBy(() -> phones.verifyCode(COMPANY, reg.accountId(), wrong)).hasMessageContaining("hatalı");
        }
        assertThatThrownBy(() -> phones.verifyCode(COMPANY, reg.accountId(), code)).hasMessageContaining("Çok fazla"); // doğru kod bile, deneme hakkı bitti

        jdbc.update("UPDATE storefront_phone_otps SET created_at = created_at - interval '2 minutes' WHERE account_id = ?", reg.accountId());
        phones.sendCode(COMPANY, reg.accountId(), "0532 111 22 33", "Test Mağaza");
        String second = SENT.get(1).replaceAll(".*kodunuz: (\\d{6}).*", "$1");
        assertThatThrownBy(() -> phones.verifyCode(COMPANY, reg.accountId(), "abc")).hasMessageContaining("hatalı");
        phones.verifyCode(COMPANY, reg.accountId(), second);
        em.flush();
        em.clear();
        assertThat(jdbc.queryForObject("SELECT phone || '|' || (phone_verified_at IS NOT NULL) FROM storefront_accounts WHERE id = ?", String.class, reg.accountId()))
                .isEqualTo("905321112233|true");
        assertThatThrownBy(() -> phones.verifyCode(COMPANY, reg.accountId(), second)).hasMessageContaining("hatalı ya da süresi dolmuş"); // tek kullanımlık
    }

    @Test
    void otp_dailyLimitsAndGatewayFailureDoNotBurnTheUsersAllowance() {
        smsWorks = true;
        SENT.clear();
        Long sf = storefront("B2C").getId();
        Registration reg = accounts.registerMember(COMPANY, sf, email(), "Mavi-Kedi-Yuruyor-91", "Limit", null);
        accounts.verifyEmail(sf, reg.verificationToken());

        smsWorks = false;
        assertThatThrownBy(() -> phones.sendCode(COMPANY, reg.accountId(), "0532 999 88 77", "T")).hasMessageContaining("SMS gönderilemedi");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_phone_otps WHERE account_id = ?", Integer.class, reg.accountId())).isZero();

        smsWorks = true;
        for (int i = 0; i < StorefrontPhoneService.MAX_PER_DAY; i++) {
            phones.sendCode(COMPANY, reg.accountId(), "0532 999 88 77", "T");
            jdbc.update("UPDATE storefront_phone_otps SET created_at = created_at - interval '2 minutes' WHERE account_id = ?", reg.accountId());
        }
        assertThatThrownBy(() -> phones.sendCode(COMPANY, reg.accountId(), "0532 999 88 77", "T")).hasMessageContaining("Günlük");

        // aynı numaraya başka hesaptan da günlük sınır (SMS istismarı)
        Registration other = accounts.registerMember(COMPANY, sf, email(), "Mavi-Kedi-Yuruyor-91", "Diğer", null);
        accounts.verifyEmail(sf, other.verificationToken());
        assertThatThrownBy(() -> phones.sendCode(COMPANY, other.accountId(), "0532 999 88 77", "T")).hasMessageContaining("Günlük");
        phones.sendCode(COMPANY, other.accountId(), "0533 000 11 22", "T");
    }

    // ───────────────────────────── Google ile giriş ─────────────────────────────

    @Test
    void google_newAccountNeedsConsent_thenCreatesVerifiedAccountWithConsentsAndSession() {
        StorefrontDto sf = googleStorefront();
        String mail = email();
        String token = idToken(KEY, "k1", CLIENT_ID, "https://accounts.google.com", mail, true, 3600, "Gül Yıldız");

        assertThatThrownBy(() -> accounts.loginWithGoogle(COMPANY, sf.getId(), token, null, ClientInfo.NONE)).isInstanceOf(ConsentRequiredException.class);
        assertThatThrownBy(() -> accounts.loginWithGoogle(COMPANY, sf.getId(), token, new ConsentSubmission(true, false, false, false, false), ClientInfo.NONE))
                .isInstanceOf(ConsentRequiredException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_accounts WHERE storefront_id = ?", Integer.class, sf.getId())).isZero();

        var session = accounts.loginWithGoogle(COMPANY, sf.getId(), token, new ConsentSubmission(true, true, false, true, false), new ClientInfo("198.51.100.4", "UA"));
        var principal = accounts.authenticate(session.rawToken()).orElseThrow();
        assertThat(principal.email()).isEqualTo(mail);
        assertThat(principal.fullName()).isEqualTo("Gül Yıldız");
        em.flush();
        assertThat(jdbc.queryForObject("SELECT status || '|' || (email_verified_at IS NOT NULL) || '|' || (password_hash IS NULL) FROM storefront_accounts WHERE id = ?", String.class, principal.accountId()))
                .isEqualTo("ACTIVE|true|true");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_consents WHERE account_id = ?", Integer.class, principal.accountId())).isEqualTo(3); // koşullar + KVKK + SMS

        // ikinci girişte onay gerekmez, aynı hesap
        var again = accounts.authenticate(accounts.loginWithGoogle(COMPANY, sf.getId(), token, null, ClientInfo.NONE).rawToken()).orElseThrow();
        assertThat(again.accountId()).isEqualTo(principal.accountId());
    }

    @Test
    void google_pendingPasswordAccountIsActivatedByVerifiedGoogleEmail_andB2bOrDisabledAreRefused() {
        StorefrontDto sf = googleStorefront();
        String mail = email();
        Registration pending = accounts.registerMember(COMPANY, sf.getId(), mail, "Mavi-Kedi-Yuruyor-91", "Bekleyen", null);
        String token = idToken(KEY, "k1", CLIENT_ID, "accounts.google.com", mail.toUpperCase(java.util.Locale.ROOT), true, 600, "Bekleyen");
        var issued = accounts.loginWithGoogle(COMPANY, sf.getId(), token, null, ClientInfo.NONE);
        em.flush(); // native kimlik doğrulama sorgusundan önce JPA değişikliği yazılsın
        var principal = accounts.authenticate(issued.rawToken()).orElseThrow();
        assertThat(principal.accountId()).isEqualTo(pending.accountId());

        em.flush();
        jdbc.update("UPDATE storefront_accounts SET status = 'DISABLED' WHERE id = ?", pending.accountId());
        em.clear();
        assertThatThrownBy(() -> accounts.loginWithGoogle(COMPANY, sf.getId(), token, null, ClientInfo.NONE)).hasMessageContaining("hatalı");
    }

    @Test
    void google_rejectsEveryInvalidToken() {
        StorefrontDto sf = googleStorefront();
        ConsentSubmission ok = new ConsentSubmission(true, true, false, false, false);
        String mail = email();
        String issuer = "https://accounts.google.com";

        assertFails(sf, ok, idToken(OTHER_KEY, "k1", CLIENT_ID, issuer, mail, true, 3600, "A"));           // başka anahtarla imzalı
        assertFails(sf, ok, idToken(KEY, "k1", "999999999999-other.apps.googleusercontent.com", issuer, mail, true, 3600, "A")); // başka vitrinin istemci kimliği
        assertFails(sf, ok, idToken(KEY, "k1", CLIENT_ID, "https://evil.example.com", mail, true, 3600, "A"));
        assertFails(sf, ok, idToken(KEY, "k1", CLIENT_ID, issuer, mail, true, -3600, "A"));                // süresi dolmuş
        assertFails(sf, ok, idToken(KEY, "k1", CLIENT_ID, issuer, mail, false, 3600, "A"));                // e-posta doğrulanmamış
        assertFails(sf, ok, idToken(KEY, "bilinmeyen-kid", CLIENT_ID, issuer, mail, true, 3600, "A"));
        assertFails(sf, ok, "bu.bir.jwt-degil");
        assertFails(sf, ok, "");
        String valid = idToken(KEY, "k1", CLIENT_ID, issuer, mail, true, 3600, "A");
        String[] p = valid.split("\\.");
        assertFails(sf, ok, p[0] + "." + b64(("{\"iss\":\"" + issuer + "\",\"aud\":\"" + CLIENT_ID + "\",\"exp\":" + (Instant.now().getEpochSecond() + 3600) + ",\"sub\":\"1\",\"email\":\"saldirgan@ornek.com\",\"email_verified\":true}").getBytes(StandardCharsets.UTF_8)) + "." + p[2]); // gövde değiştirilmiş
        // alg=none ve HS256 (açık anahtarı gizli anahtar sayma) saldırıları
        String none = b64("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8)) + "." + p[1] + ".";
        assertFails(sf, ok, none);
        assertFails(sf, ok, b64("{\"alg\":\"HS256\",\"kid\":\"k1\"}".getBytes(StandardCharsets.UTF_8)) + "." + p[1] + "." + b64(new byte[32]));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_accounts WHERE storefront_id = ?", Integer.class, sf.getId())).isZero();
    }

    @Test
    void google_isOffWithoutClientId_andForB2bStorefronts() {
        StorefrontDto plain = storefront("B2C"); // Google istemci kimliği tanımsız
        String token = idToken(KEY, "k1", CLIENT_ID, "https://accounts.google.com", email(), true, 3600, "A");
        assertThatThrownBy(() -> accounts.loginWithGoogle(COMPANY, plain.getId(), token, new ConsentSubmission(true, true, false, false, false), ClientInfo.NONE))
                .hasMessageContaining("Google ile giriş kapalı");
        StorefrontDto b2b = storefront("B2B");
        assertThatThrownBy(() -> accounts.loginWithGoogle(COMPANY, b2b.getId(), token, null, ClientInfo.NONE)).isInstanceOf(BusinessRuleViolationException.class);
        StorefrontDto bad = new StorefrontDto();
        bad.setCode("S3D-BAD-" + (seq++));
        bad.setName("x");
        bad.setStorefrontType("B2C");
        bad.setGoogleClientId("https://evil.example.com");
        assertThatThrownBy(() -> storefronts.create(COMPANY, bad)).hasMessageContaining("Google istemci kimliği");
    }

    // ───────────────────────────── yardımcılar ─────────────────────────────

    private void assertFails(StorefrontDto sf, ConsentSubmission c, String token) {
        assertThatThrownBy(() -> accounts.loginWithGoogle(COMPANY, sf.getId(), token, c, ClientInfo.NONE))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Google doğrulaması başarısız");
    }

    private StorefrontDto storefront(String type) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3D-" + (seq++));
        d.setName("Kimlik Test Vitrini");
        d.setStorefrontType(type);
        StorefrontDto created = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, created.getId(), "TEST");
        return created;
    }

    private StorefrontDto googleStorefront() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3D-G-" + (seq++));
        d.setName("Google Vitrini");
        d.setStorefrontType("B2C");
        d.setGoogleClientId(CLIENT_ID);
        StorefrontDto created = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, created.getId(), "TEST");
        for (PageDto p : catalog.listPages(COMPANY, created.getId())) {
            catalog.updatePage(COMPANY, p.id(), new PageDto(p.id(), p.storefrontId(), p.pageType(), p.slug(), p.title(), "Metin", true, true, p.sortOrder(), p.isRequired()));
        }
        return created;
    }

    private String email() {
        return "kimlik" + (seq++) + "@ornek.com";
    }

    private static String idToken(KeyPair signer, String kid, String aud, String iss, String email, boolean verified, long expiresInSeconds, String name) {
        try {
            String header = b64(("{\"alg\":\"RS256\",\"typ\":\"JWT\",\"kid\":\"" + kid + "\"}").getBytes(StandardCharsets.UTF_8));
            String payload = b64(("{\"iss\":\"" + iss + "\",\"aud\":\"" + aud + "\",\"sub\":\"1234567890\",\"email\":\"" + email + "\",\"email_verified\":" + verified
                    + ",\"name\":\"" + name + "\",\"exp\":" + (Instant.now().getEpochSecond() + expiresInSeconds) + "}").getBytes(StandardCharsets.UTF_8));
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(signer.getPrivate());
            s.update((header + "." + payload).getBytes(StandardCharsets.US_ASCII));
            return header + "." + payload + "." + b64(s.sign());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            return g.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer startJwks() {
        try {
            RSAPublicKey pub = (RSAPublicKey) KEY.getPublic();
            String body = "{\"keys\":[{\"kty\":\"RSA\",\"alg\":\"RS256\",\"use\":\"sig\",\"kid\":\"k1\",\"n\":\"" + b64(unsigned(pub.getModulus().toByteArray()))
                    + "\",\"e\":\"" + b64(unsigned(pub.getPublicExponent().toByteArray())) + "\"}]}";
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.createContext("/certs", ex -> {
                byte[] out = body.getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, out.length);
                ex.getResponseBody().write(out);
                ex.close();
            });
            s.start();
            return s;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] unsigned(byte[] b) {
        return b.length > 1 && b[0] == 0 ? java.util.Arrays.copyOfRange(b, 1, b.length) : b;
    }
}
