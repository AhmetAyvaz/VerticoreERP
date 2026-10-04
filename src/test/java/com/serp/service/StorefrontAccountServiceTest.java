package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.service.StorefrontAccountService.Issued;
import com.serp.service.StorefrontAccountService.Registration;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import com.serp.web.dto.StorefrontDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S3a - vitrin hesapları: kayıt, e-posta doğrulama, giriş + kilit, oturum, parola sıfırlama, izolasyon, jeton saklama. */
@SpringBootTest
@Transactional
class StorefrontAccountServiceTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";

    @Autowired StorefrontAccountService service;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontPlatformService platform;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    private StorefrontDto storefront(String type, String status) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3A-" + (seq++));
        d.setName("Hesap Test Vitrini");
        d.setStorefrontType(type);
        StorefrontDto created = storefronts.create(COMPANY, d);
        if (!"DRAFT".equals(status)) {
            created = storefronts.setStatusByPlatform(COMPANY, created.getId(), status);
        }
        return created;
    }

    private String email() {
        return "uye" + (seq++) + "@ornek.com";
    }

    @Test
    void registration_isOnlyForOpenB2cStorefronts_andValidatesInput() {
        StorefrontDto draft = storefront("B2C", "DRAFT");
        StorefrontDto b2b = storefront("B2B", "TEST");
        StorefrontDto open = storefront("B2C", "TEST");

        assertThatThrownBy(() -> service.registerMember(COMPANY, draft.getId(), email(), PASSWORD, "Ali", null)).hasMessageContaining("üyelik almıyor");
        assertThatThrownBy(() -> service.registerMember(COMPANY, b2b.getId(), email(), PASSWORD, "Ali", null)).hasMessageContaining("bayi başvurusu");
        assertThatThrownBy(() -> service.registerMember(999L, open.getId(), email(), PASSWORD, "Ali", null)).hasMessageContaining("Vitrin bulunamadı");
        assertThatThrownBy(() -> service.registerMember(COMPANY, open.getId(), "gecersiz", PASSWORD, "Ali", null)).hasMessageContaining("e-posta");
        assertThatThrownBy(() -> service.registerMember(COMPANY, open.getId(), email(), "12345678", "Ali", null)).hasMessageContaining("yaygın");
        assertThatThrownBy(() -> service.registerMember(COMPANY, open.getId(), email(), "kisa", "Ali", null)).hasMessageContaining("en az 8");

        String mail = email();
        service.registerMember(COMPANY, open.getId(), mail.toUpperCase(java.util.Locale.ROOT), PASSWORD, "Ali Veli", "05320000000");
        assertThatThrownBy(() -> service.registerMember(COMPANY, open.getId(), mail, PASSWORD, "Ali", null)).hasMessageContaining("zaten bir hesap");
        StorefrontDto other = storefront("B2C", "TEST");
        assertThat(service.registerMember(COMPANY, other.getId(), mail, PASSWORD, "Ali", null).accountId()).isNotNull(); // başka vitrinde aynı e-posta serbest
    }

    @Test
    void verifyThenLogin_createsHashedOpaqueSession_thatAuthenticatesAndLogsOut() {
        StorefrontDto sf = storefront("B2C", "TEST");
        String mail = email();
        Registration reg = service.registerMember(COMPANY, sf.getId(), mail, PASSWORD, "Ayşe Yılmaz", null);

        assertThatThrownBy(() -> service.login(sf.getId(), mail, PASSWORD)).hasMessageContaining("hatalı ya da hesap etkin değil"); // doğrulanmadı
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_account_tokens WHERE token_hash = ?", Integer.class, reg.verificationToken())).isZero(); // ham jeton saklanmaz
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_account_tokens WHERE account_id = ? AND token_hash = ?", Integer.class,
                reg.accountId(), StorefrontAccountService.sha256(reg.verificationToken()))).isEqualTo(1);

        service.verifyEmail(sf.getId(), reg.verificationToken());
        assertThatThrownBy(() -> service.verifyEmail(sf.getId(), reg.verificationToken())).hasMessageContaining("geçersiz"); // tek kullanımlık

        Issued session = service.login(sf.getId(), mail.toUpperCase(java.util.Locale.ROOT), PASSWORD);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_sessions WHERE token_hash = ?", Integer.class, session.rawToken())).isZero();
        SessionPrincipal p = service.authenticate(session.rawToken()).orElseThrow();
        assertThat(p.accountId()).isEqualTo(reg.accountId());
        assertThat(p.companyId()).isEqualTo(COMPANY);
        assertThat(p.storefrontId()).isEqualTo(sf.getId());
        assertThat(p.accountType()).isEqualTo("B2C_MEMBER");
        assertThat(p.impersonatedBy()).isNull();

        assertThat(service.authenticate("uydurma-anahtar")).isEmpty();
        assertThat(service.authenticate(null)).isEmpty();
        jdbc.update("UPDATE storefront_sessions SET expires_at = ? WHERE id = ?", java.time.LocalDateTime.now().minusMinutes(1), p.sessionId());
        assertThat(service.authenticate(session.rawToken())).isEmpty(); // süresi dolmuş

        Issued second = service.login(sf.getId(), mail, PASSWORD);
        service.logout(second.rawToken());
        assertThat(service.authenticate(second.rawToken())).isEmpty();
    }

    @Test
    void verificationTokenIsScopedToItsStorefront_andLoginErrorsAreIdentical() {
        StorefrontDto a = storefront("B2C", "TEST");
        StorefrontDto b = storefront("B2C", "TEST");
        Registration reg = service.registerMember(COMPANY, a.getId(), email(), PASSWORD, "A", null);
        assertThatThrownBy(() -> service.verifyEmail(b.getId(), reg.verificationToken())).hasMessageContaining("geçersiz");
        service.verifyEmail(a.getId(), reg.verificationToken());

        String mail = email();
        Registration real = service.registerMember(COMPANY, a.getId(), mail, PASSWORD, "B", null);
        service.verifyEmail(a.getId(), real.verificationToken());
        String unknown = catchMessage(() -> service.login(a.getId(), "yok@ornek.com", PASSWORD));
        String wrongPassword = catchMessage(() -> service.login(a.getId(), mail, "Yanlis-Parola-12"));
        String otherStorefront = catchMessage(() -> service.login(b.getId(), mail, PASSWORD));
        assertThat(unknown).isEqualTo(wrongPassword).isEqualTo(otherStorefront);
    }

    @Test
    void lockout_afterFiveFailures_blocksEvenTheRightPassword_untilItExpires() {
        StorefrontDto sf = storefront("B2C", "TEST");
        String mail = email();
        Registration reg = service.registerMember(COMPANY, sf.getId(), mail, PASSWORD, "K", null);
        service.verifyEmail(sf.getId(), reg.verificationToken());

        for (int i = 0; i < StorefrontAccountService.MAX_FAILED_ATTEMPTS; i++) {
            assertThatThrownBy(() -> service.login(sf.getId(), mail, "Yanlis-Parola-12")).hasMessageContaining("hatalı");
        }
        assertThatThrownBy(() -> service.login(sf.getId(), mail, PASSWORD)).hasMessageContaining("kilitlendi");

        em.flush();
        jdbc.update("UPDATE storefront_accounts SET locked_until = ? WHERE id = ?", java.time.LocalDateTime.now().minusMinutes(1), reg.accountId());
        em.clear(); // native UPDATE sonrası birinci seviye önbellek eski kilit zamanını tutmasın
        assertThat(service.login(sf.getId(), mail, PASSWORD).rawToken()).isNotBlank();
        assertThat(jdbc.queryForObject("SELECT failed_attempts FROM storefront_accounts WHERE id = ?", Integer.class, reg.accountId())).isZero();
    }

    @Test
    void passwordReset_isGeneric_singleUse_policyChecked_andClosesSessions() {
        StorefrontDto sf = storefront("B2C", "TEST");
        String mail = email();
        Registration reg = service.registerMember(COMPANY, sf.getId(), mail, PASSWORD, "R", null);
        service.verifyEmail(sf.getId(), reg.verificationToken());
        Issued session = service.login(sf.getId(), mail, PASSWORD);

        assertThat(service.requestPasswordReset(sf.getId(), "yok@ornek.com")).isEmpty();
        Issued reset = service.requestPasswordReset(sf.getId(), mail).orElseThrow();

        assertThatThrownBy(() -> service.resetPassword(sf.getId(), reset.rawToken(), "12345678")).hasMessageContaining("yaygın");
        service.resetPassword(sf.getId(), reset.rawToken(), "Yeni-Parola-Cok-Guzel-55"); // zayıf deneme jetonu tüketmedi
        assertThatThrownBy(() -> service.resetPassword(sf.getId(), reset.rawToken(), "Baska-Parola-Cok-Guzel-66")).hasMessageContaining("geçersiz");

        assertThat(service.authenticate(session.rawToken())).isEmpty(); // eski oturumlar kapandı
        assertThatThrownBy(() -> service.login(sf.getId(), mail, PASSWORD)).hasMessageContaining("hatalı");
        assertThat(service.login(sf.getId(), mail, "Yeni-Parola-Cok-Guzel-55").rawToken()).isNotBlank();

        service.changePassword(COMPANY, reg.accountId(), "Yeni-Parola-Cok-Guzel-55", "Ucuncu-Parola-Cok-Guzel-77");
        assertThatThrownBy(() -> service.changePassword(COMPANY, reg.accountId(), "yanlis", "Dorduncu-Parola-Guzel-88")).hasMessageContaining("Mevcut parola");
        assertThatThrownBy(() -> service.changePassword(999L, reg.accountId(), "Ucuncu-Parola-Cok-Guzel-77", "Dorduncu-Parola-Guzel-88")).hasMessageContaining("Hesap bulunamadı");
        assertThat(service.login(sf.getId(), mail, "Ucuncu-Parola-Cok-Guzel-77").rawToken()).isNotBlank();
    }

    @Test
    void passwordIsStoredAsBcryptHash_neverPlain() {
        StorefrontDto sf = storefront("B2C", "TEST");
        Registration reg = service.registerMember(COMPANY, sf.getId(), email(), PASSWORD, "H", null);
        String hash = jdbc.queryForObject("SELECT password_hash FROM storefront_accounts WHERE id = ?", String.class, reg.accountId());
        assertThat(hash).startsWith("$2").doesNotContain(PASSWORD);
        List<String> columns = jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_name = 'storefront_accounts'", String.class);
        assertThat(columns).doesNotContain("password");
    }

    private static String catchMessage(Runnable r) {
        try {
            r.run();
            return "no-error";
        } catch (BusinessRuleViolationException e) {
            return e.getMessage();
        }
    }
}
