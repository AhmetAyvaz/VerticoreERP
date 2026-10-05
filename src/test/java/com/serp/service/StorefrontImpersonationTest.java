package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import com.serp.service.StorefrontImpersonationService.Started;
import com.serp.web.dto.StorefrontDto;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S3e - plasiyerin bayi adına girişi: gerekçe, kısa ömür, uzamayan oturum, işaretli kimlik, denetim izi, kısıtlar. */
@SpringBootTest
@Transactional
class StorefrontImpersonationTest {

    private static final Long COMPANY = 1L;
    private static final Long ERP_USER = 6296L; // gerçek kullanıcı (denetim kaydı FK'si)
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";

    @Autowired StorefrontImpersonationService impersonation;
    @Autowired StorefrontAccountService accounts;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontRepository storefrontRepository;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    private Storefront b2b(String status) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3E-" + (seq++));
        d.setName("Bayi Portalı");
        d.setStorefrontType("B2B");
        Long id = storefronts.create(COMPANY, d).getId();
        if (!"DRAFT".equals(status)) {
            storefronts.setStatusByPlatform(COMPANY, id, status);
        }
        return storefrontRepository.findById(id).orElseThrow();
    }

    @Test
    void start_requiresReason_activeB2bAccount_openStorefront_andIsAudited() {
        LocalDateTime before = LocalDateTime.now().minusSeconds(5);
        try {
            Storefront sf = b2b("TEST");
            var dealer = accounts.createAccount(sf, "B2B_USER", "ORDERER", "bayi" + (seq++) + "@ornek.com", PASSWORD, "Bayi Kullanıcı", null, "ACTIVE");
            dealer.setCustomerId(777L);
            var pending = accounts.createAccount(sf, "B2B_USER", "VIEWER", "bekleyen" + (seq++) + "@ornek.com", null, "Bekleyen", null, "PENDING");
            var member = accounts.createAccount(storefrontRepository.findById(b2c().getId()).orElseThrow(), "B2C_MEMBER", null, "uye" + (seq++) + "@ornek.com", PASSWORD, "Üye", null, "ACTIVE");
            Storefront draft = b2b("DRAFT");
            var inDraft = accounts.createAccount(draft, "B2B_USER", "ADMIN", "taslak" + (seq++) + "@ornek.com", PASSWORD, "Taslak", null, "ACTIVE");

            assertThatThrownBy(() -> impersonation.start(COMPANY, ERP_USER, dealer.getId(), "  ", null, null)).hasMessageContaining("gerekçe");
            assertThatThrownBy(() -> impersonation.start(COMPANY, ERP_USER, dealer.getId(), "kısa", null, null)).hasMessageContaining("gerekçe");
            assertThatThrownBy(() -> impersonation.start(COMPANY, ERP_USER, pending.getId(), "telefonla sipariş", null, null)).hasMessageContaining("etkin bir bayi");
            assertThatThrownBy(() -> impersonation.start(COMPANY, ERP_USER, member.getId(), "telefonla sipariş", null, null)).hasMessageContaining("etkin bir bayi");
            assertThatThrownBy(() -> impersonation.start(COMPANY, ERP_USER, inDraft.getId(), "telefonla sipariş", null, null)).hasMessageContaining("erişime açık değil");
            assertThatThrownBy(() -> impersonation.start(999L, ERP_USER, dealer.getId(), "telefonla sipariş", null, null)).hasMessageContaining("Hesap bulunamadı");

            Started s = impersonation.start(COMPANY, ERP_USER, dealer.getId(), "Müşteri telefonla sipariş verdi", "198.51.100.9", "UA");
            assertThat(s.email()).isEqualTo(dealer.getEmail());
            em.flush();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE event_type = 'STOREFRONT_IMPERSONATION' AND created_by = ? AND created_at >= ? AND message LIKE ?",
                    Integer.class, ERP_USER, before, "%Müşteri telefonla sipariş verdi%")).isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM audit_logs WHERE event_type IN ('STOREFRONT_IMPERSONATION', 'STOREFRONT_IMPERSONATION_END') AND created_by = ? AND created_at >= ?", ERP_USER, before);
        }
    }

    @Test
    void session_isMarkedShortLivedNeverSlides_andOwnerOnlyActionsAreBlocked() {
        LocalDateTime before = LocalDateTime.now().minusSeconds(5);
        try {
            Storefront sf = b2b("LIVE");
            var dealer = accounts.createAccount(sf, "B2B_USER", "ADMIN", "yonetici" + (seq++) + "@ornek.com", PASSWORD, "Yönetici", null, "ACTIVE");
            // oturum doğrulaması bağlı carinin AKTİF olmasını ister (S8b): gerçek bir cari açılır
            Long customerId = jdbc.queryForObject("INSERT INTO customers (company_id, customer_code, company_name, is_active, balance, risk_limit, created_at) VALUES (?, ?, 'Bayi', TRUE, 0, 0, now()) RETURNING id", Long.class, COMPANY, "IMP-" + (seq++));
            dealer.setCustomerId(customerId);
            Started s = impersonation.start(COMPANY, ERP_USER, dealer.getId(), "Saha satışı sipariş girişi", null, null);
            em.flush();

            SessionPrincipal p = accounts.authenticate(s.session().rawToken()).orElseThrow();
            assertThat(p.impersonatedBy()).isEqualTo(ERP_USER);
            assertThat(p.impersonated()).isTrue();
            assertThat(p.customerId()).isEqualTo(customerId);
            assertThatThrownBy(p::requireDirect).hasMessageContaining("yalnızca hesap sahibi");

            assertThat(s.session().expiresAt()).isBefore(LocalDateTime.now().plusHours(4).plusMinutes(1)).isAfter(LocalDateTime.now().plusHours(3));
            LocalDateTime stored = jdbc.queryForObject("SELECT expires_at FROM storefront_sessions WHERE id = ?", LocalDateTime.class, p.sessionId());
            accounts.authenticate(s.session().rawToken()); // tekrar kullanım süreyi uzatmaz
            assertThat(jdbc.queryForObject("SELECT expires_at FROM storefront_sessions WHERE id = ?", LocalDateTime.class, p.sessionId())).isEqualTo(stored);

            // normal giriş oturumu ise işaretsizdir ve kayan süreyle uzar
            var own = accounts.authenticate(accounts.login(sf.getId(), dealer.getEmail(), PASSWORD).rawToken()).orElseThrow();
            assertThat(own.impersonated()).isFalse();
            own.requireDirect();

            org.assertj.core.api.Assertions.assertThatCode(() -> impersonation.stop(COMPANY, 1L, s.session().rawToken())).doesNotThrowAnyException(); // başka kullanıcı kapatamaz (sessizce yok sayılır)
            assertThat(accounts.authenticate(s.session().rawToken())).isPresent();
            impersonation.stop(COMPANY, ERP_USER, s.session().rawToken());
            assertThat(accounts.authenticate(s.session().rawToken())).isEmpty();
        } finally {
            jdbc.update("DELETE FROM audit_logs WHERE event_type IN ('STOREFRONT_IMPERSONATION', 'STOREFRONT_IMPERSONATION_END') AND created_by = ? AND created_at >= ?", ERP_USER, before);
        }
    }

    private StorefrontDto b2c() {
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3E-C-" + (seq++));
        d.setName("Mağaza");
        d.setStorefrontType("B2C");
        return storefronts.create(COMPANY, d);
    }
}
