package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.service.StorefrontAccountAdminService.AccountDto;
import com.serp.web.dto.StorefrontDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S3f - ERP vitrin hesapları: liste, devre dışı/etkin, 2FA sıfırlama, şirket izolasyonu, sır sızıntısı yok. */
@SpringBootTest
@Transactional
class StorefrontAccountAdminServiceTest {

    private static final Long COMPANY = 1L;
    private static final Long OTHER = 666L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";

    @Autowired StorefrontAccountAdminService admin;
    @Autowired StorefrontAccountService accounts;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontRepository storefrontRepository;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    private Storefront storefront(String type) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3F-" + (seq++));
        d.setName("Hesap Yönetimi");
        d.setStorefrontType(type);
        Long id = storefronts.create(COMPANY, d).getId();
        storefronts.setStatusByPlatform(COMPANY, id, "TEST");
        return storefrontRepository.findById(id).orElseThrow();
    }

    @Test
    void list_filtersByTypeAndCompany_andExposesNoSecrets() {
        Storefront sf = storefront("B2B");
        var admin1 = accounts.createAccount(sf, "B2B_USER", "ADMIN", "a" + (seq++) + "@ornek.com", PASSWORD, "Yönetici", null, "ACTIVE");
        accounts.createAccount(sf, "B2B_USER", "VIEWER", "b" + (seq++) + "@ornek.com", null, "Bekleyen", null, "PENDING");

        List<AccountDto> all = admin.list(COMPANY, sf.getId(), null);
        assertThat(all).hasSize(2);
        assertThat(admin.list(COMPANY, sf.getId(), "B2C_MEMBER")).isEmpty();
        assertThat(admin.list(COMPANY, sf.getId(), "B2B_USER")).hasSize(2);
        assertThat(admin.list(OTHER, sf.getId(), null)).isEmpty();
        assertThat(all.toString()).doesNotContain("$2").doesNotContain("password").doesNotContain("totpSecret");
        assertThat(all.stream().filter(a -> a.id().equals(admin1.getId())).findFirst().orElseThrow().status()).isEqualTo("ACTIVE");
    }

    @Test
    void disableEnable_closesSessions_andOnlyActiveOrDisabledCanChange() {
        Storefront sf = storefront("B2C");
        String mail = "d" + (seq++) + "@ornek.com";
        var acc = accounts.createAccount(sf, "B2C_MEMBER", null, mail, PASSWORD, "D", null, "ACTIVE");
        var session = accounts.login(sf.getId(), mail, PASSWORD);
        em.flush();
        assertThat(accounts.authenticate(session.rawToken())).isPresent();

        assertThat(admin.setEnabled(COMPANY, acc.getId(), false).status()).isEqualTo("DISABLED");
        assertThat(accounts.authenticate(session.rawToken())).isEmpty();
        assertThatThrownBy(() -> accounts.login(sf.getId(), mail, PASSWORD)).hasMessageContaining("hatalı");
        assertThat(admin.setEnabled(COMPANY, acc.getId(), true).status()).isEqualTo("ACTIVE");
        em.flush();
        assertThat(accounts.login(sf.getId(), mail, PASSWORD).rawToken()).isNotBlank();

        var pending = accounts.createAccount(sf, "B2C_MEMBER", null, "p" + (seq++) + "@ornek.com", PASSWORD, "P", null, "PENDING");
        assertThatThrownBy(() -> admin.setEnabled(COMPANY, pending.getId(), false)).hasMessageContaining("Yalnızca etkin ya da devre dışı");
        assertThatThrownBy(() -> admin.setEnabled(OTHER, acc.getId(), false)).hasMessageContaining("Hesap bulunamadı");
    }

    @Test
    void resetTotp_turnsTwoFactorOffForTheUser_andRespectsCompanyScope() {
        Storefront sf = storefront("B2B");
        String mail = "t" + (seq++) + "@ornek.com";
        var acc = accounts.createAccount(sf, "B2B_USER", "ADMIN", mail, PASSWORD, "T", null, "ACTIVE");
        var setup = accounts.beginTotp(COMPANY, acc.getId(), "Bayi");
        String code = codeFor(setup.secret());
        accounts.confirmTotp(COMPANY, acc.getId(), code);
        em.flush();
        assertThat(admin.list(COMPANY, sf.getId(), null).get(0).totpEnabled()).isTrue();

        assertThatThrownBy(() -> admin.resetTotp(OTHER, acc.getId())).hasMessageContaining("Hesap bulunamadı");
        assertThat(admin.resetTotp(COMPANY, acc.getId()).totpEnabled()).isFalse();
        assertThat(accounts.login(sf.getId(), mail, PASSWORD).rawToken()).isNotBlank();
        assertThat(admin.consentHistory(COMPANY, acc.getId())).isEmpty();
        assertThatThrownBy(() -> admin.consentHistory(OTHER, acc.getId())).hasMessageContaining("Hesap bulunamadı");
    }

    @Autowired com.serp.security.TotpService totp;

    private String codeFor(String secret) {
        for (int c = 0; c < 1_000_000; c++) {
            String candidate = String.format("%06d", c);
            if (totp.verifyCode(secret, candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException();
    }
}
