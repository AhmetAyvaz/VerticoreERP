package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.security.SecretCodec;
import com.serp.security.TotpService;
import com.serp.service.DealerUserService.Invited;
import com.serp.service.DealerUserService.UserDto;
import com.serp.service.StorefrontAccountService.TotpSetup;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S3b2 - bayi kullanıcıları (yönetici + ek kullanıcı), rol/devre dışı yönetimi, iki adımlı doğrulama (TOTP). */
@SpringBootTest
@Transactional
class DealerUserServiceTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";

    @Autowired DealerUserService users;
    @Autowired StorefrontAccountService accounts;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontRepository storefrontRepository;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired TotpService totp;
    @Autowired SecretCodec secrets;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    private record Dealer(Storefront storefront, Long adminId, String adminEmail, Long customerId) {}

    /** Onaylanmış bir bayi: aktif yönetici hesabı + cari bağlantısı (cari kaydı bu test için gerekmez, kimlik yeterli). */
    private Dealer dealer() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3B2-" + (seq++));
        d.setName("Bayi Portalı");
        d.setStorefrontType("B2B");
        d.setDefaultRiskLimit(BigDecimal.ZERO);
        Long id = storefronts.create(COMPANY, d).getId();
        storefronts.setStatusByPlatform(COMPANY, id, "TEST");
        Storefront sf = storefrontRepository.findById(id).orElseThrow();
        String email = "yonetici" + (seq++) + "@ornek.com";
        // oturum doğrulaması bağlı carinin AKTİF olmasını ister (S8b): gerçek bir cari açılır
        Long customerId = jdbc.queryForObject("INSERT INTO customers (company_id, customer_code, company_name, is_active, balance, risk_limit, created_at) VALUES (?, ?, 'Bayi', TRUE, 0, 0, now()) RETURNING id", Long.class, COMPANY, "DU-" + seq);
        var admin = accounts.createAccount(sf, "B2B_USER", "ADMIN", email, PASSWORD, "Bayi Yöneticisi", null, "ACTIVE");
        admin.setCustomerId(customerId);
        return new Dealer(sf, admin.getId(), email, customerId);
    }

    @Test
    void adminInvitesExtraUsers_whoActivateWithTheInvite_andAreListedInTheirDealerOnly() {
        Dealer a = dealer();
        Dealer b = dealer();
        String mail = "siparis" + (seq++) + "@ornek.com";

        Invited invited = users.invite(COMPANY, a.adminId(), mail, "Sipariş Veren", "05320000000", "ORDERER");
        em.flush(); // JPA değişiklikleri native sorgudan önce yazılsın
        assertThat(jdbc.queryForObject("SELECT status || '|' || dealer_role || '|' || customer_id FROM storefront_accounts WHERE id = ?", String.class, invited.accountId()))
                .isEqualTo("PENDING|ORDERER|" + a.customerId());
        assertThatThrownBy(() -> accounts.login(a.storefront().getId(), mail, PASSWORD)).hasMessageContaining("hatalı");

        accounts.acceptInvite(a.storefront().getId(), invited.invite().rawToken(), PASSWORD);
        var principal = accounts.authenticate(accounts.login(a.storefront().getId(), mail, PASSWORD).rawToken()).orElseThrow();
        assertThat(principal.dealerRole()).isEqualTo("ORDERER");
        assertThat(principal.customerId()).isEqualTo(a.customerId());

        List<UserDto> mine = users.list(COMPANY, a.adminId());
        assertThat(mine).extracting(UserDto::email).containsExactlyInAnyOrder(a.adminEmail(), mail);
        assertThat(users.list(COMPANY, b.adminId())).extracting(UserDto::email).containsExactly(b.adminEmail()); // başka bayiyi görmez

        assertThatThrownBy(() -> users.invite(COMPANY, a.adminId(), mail, "Aynı", null, "VIEWER")).hasMessageContaining("zaten bir hesap");
        assertThatThrownBy(() -> users.invite(COMPANY, a.adminId(), "x" + seq + "@ornek.com", "Yönetici Olmaya Çalışan", null, "ADMIN")).hasMessageContaining("ORDERER");
    }

    @Test
    void onlyTheDealerAdminCanManageUsers_andNeverAcrossDealers() {
        Dealer a = dealer();
        Dealer b = dealer();
        Invited aUser = users.invite(COMPANY, a.adminId(), "kullanici" + (seq++) + "@ornek.com", "Kullanıcı", null, "VIEWER");
        accounts.acceptInvite(a.storefront().getId(), aUser.invite().rawToken(), PASSWORD);

        assertThatThrownBy(() -> users.list(COMPANY, aUser.accountId())).hasMessageContaining("yalnızca bayi yöneticisi"); // ek kullanıcı yönetemez
        assertThatThrownBy(() -> users.invite(COMPANY, aUser.accountId(), "y" + seq + "@ornek.com", "Y", null, "VIEWER")).hasMessageContaining("yalnızca bayi yöneticisi");
        assertThatThrownBy(() -> users.changeRole(COMPANY, b.adminId(), aUser.accountId(), "ORDERER")).hasMessageContaining("Kullanıcı bulunamadı"); // başka bayinin kullanıcısı
        assertThatThrownBy(() -> users.setEnabled(COMPANY, b.adminId(), aUser.accountId(), false)).hasMessageContaining("Kullanıcı bulunamadı");
        assertThatThrownBy(() -> users.changeRole(COMPANY, a.adminId(), a.adminId(), "VIEWER")).hasMessageContaining("yöneticisi üzerinde"); // kendi rolünü düşüremez
        assertThatThrownBy(() -> users.list(999L, a.adminId())).hasMessageContaining("Hesap bulunamadı");
    }

    @Test
    void roleChange_disable_enable_andSessionsClose() {
        Dealer d = dealer();
        String mail = "rol" + (seq++) + "@ornek.com";
        Invited u = users.invite(COMPANY, d.adminId(), mail, "Rol Test", null, "VIEWER");
        assertThatThrownBy(() -> users.setEnabled(COMPANY, d.adminId(), u.accountId(), false)).hasMessageContaining("Daveti kabul etmemiş");
        StorefrontAccountService.Issued fresh = users.resendInvite(COMPANY, d.adminId(), u.accountId());
        assertThatThrownBy(() -> accounts.acceptInvite(d.storefront().getId(), u.invite().rawToken(), PASSWORD)).hasMessageContaining("geçersiz"); // eski davet iptal
        accounts.acceptInvite(d.storefront().getId(), fresh.rawToken(), PASSWORD);

        assertThat(users.changeRole(COMPANY, d.adminId(), u.accountId(), "ORDERER").dealerRole()).isEqualTo("ORDERER");
        assertThatThrownBy(() -> users.changeRole(COMPANY, d.adminId(), u.accountId(), "ADMIN")).hasMessageContaining("ORDERER veya VIEWER");
        assertThatThrownBy(() -> users.resendInvite(COMPANY, d.adminId(), u.accountId())).hasMessageContaining("kabul etmemiş");

        var session = accounts.login(d.storefront().getId(), mail, PASSWORD);
        assertThat(accounts.authenticate(session.rawToken())).isPresent();
        assertThat(users.setEnabled(COMPANY, d.adminId(), u.accountId(), false).status()).isEqualTo("DISABLED");
        assertThat(accounts.authenticate(session.rawToken())).isEmpty();
        assertThatThrownBy(() -> accounts.login(d.storefront().getId(), mail, PASSWORD)).hasMessageContaining("hatalı");
        assertThat(users.setEnabled(COMPANY, d.adminId(), u.accountId(), true).status()).isEqualTo("ACTIVE");
        assertThat(accounts.login(d.storefront().getId(), mail, PASSWORD).rawToken()).isNotBlank();
    }

    @Test
    void totp_setupConfirmLoginDisable_andResetByCompany() {
        Dealer d = dealer();
        Long sf = d.storefront().getId();
        assertThatThrownBy(() -> accounts.confirmTotp(COMPANY, d.adminId(), "123456")).hasMessageContaining("başlatın");

        TotpSetup setup = accounts.beginTotp(COMPANY, d.adminId(), "Örnek Bayi Portalı");
        assertThat(setup.otpauthUri()).startsWith("otpauth://totp/").contains("secret=" + setup.secret());
        em.flush();
        assertThat(jdbc.queryForObject("SELECT totp_secret FROM storefront_accounts WHERE id = ?", String.class, d.adminId())).startsWith("gcm:").doesNotContain(setup.secret()); // şifreli saklanır
        assertThat(accounts.login(sf, d.adminEmail(), PASSWORD).rawToken()).isNotBlank(); // doğrulanana kadar etkin değil

        assertThatThrownBy(() -> accounts.confirmTotp(COMPANY, d.adminId(), "000000")).hasMessageContaining("hatalı");
        accounts.confirmTotp(COMPANY, d.adminId(), code(setup.secret()));
        assertThatThrownBy(() -> accounts.beginTotp(COMPANY, d.adminId(), "X")).hasMessageContaining("zaten etkin");

        // parola doğru + kod yok: kod istenir, hatalı deneme SAYILMAZ
        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> accounts.login(sf, d.adminEmail(), PASSWORD)).isInstanceOf(TotpRequiredException.class);
        }
        em.flush();
        assertThat(jdbc.queryForObject("SELECT failed_attempts FROM storefront_accounts WHERE id = ?", Integer.class, d.adminId())).isZero();
        // parola yanlışsa kod istenmez (hesap varlığı/2FA durumu sızmaz)
        assertThatThrownBy(() -> accounts.login(sf, d.adminEmail(), "Yanlis-Parola-12")).isNotInstanceOf(TotpRequiredException.class).hasMessageContaining("hatalı");
        assertThatThrownBy(() -> accounts.login(sf, d.adminEmail(), PASSWORD, "000000")).hasMessageContaining("hatalı"); // yanlış kod = hatalı deneme
        assertThat(accounts.login(sf, d.adminEmail(), PASSWORD, code(setup.secret())).rawToken()).isNotBlank();

        assertThatThrownBy(() -> accounts.disableTotp(COMPANY, d.adminId(), "yanlis")).hasMessageContaining("Parola hatalı");
        accounts.disableTotp(COMPANY, d.adminId(), PASSWORD);
        assertThat(accounts.login(sf, d.adminEmail(), PASSWORD).rawToken()).isNotBlank();

        TotpSetup again = accounts.beginTotp(COMPANY, d.adminId(), "Örnek");
        accounts.confirmTotp(COMPANY, d.adminId(), code(again.secret()));
        accounts.resetTotp(COMPANY, d.adminId()); // kurum sıfırlar
        assertThat(accounts.login(sf, d.adminEmail(), PASSWORD).rawToken()).isNotBlank();
        assertThatThrownBy(() -> accounts.resetTotp(999L, d.adminId())).hasMessageContaining("Hesap bulunamadı");
    }

    /** Geçerli TOTP kodu: servisteki aynı algoritmayla, mevcut 30 sn penceresi için üretilir (testte bağımsız hesap). */
    private String code(String base32Secret) {
        // TotpService yalnızca doğrulama sunar; mevcut pencere ve komşuları denenerek geçerli bir 6 hane bulunur
        for (int c = 0; c < 1_000_000; c++) {
            String candidate = String.format("%06d", c);
            if (totp.verifyCode(base32Secret, candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("kod üretilemedi " + Instant.now());
    }
}
