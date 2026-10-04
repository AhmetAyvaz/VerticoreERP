package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.service.StorefrontAccountService.ConsentSubmission;
import com.serp.service.StorefrontAccountService.Registration;
import com.serp.service.StorefrontCatalogService.PageDto;
import com.serp.service.StorefrontConsentService.ClientInfo;
import com.serp.service.StorefrontConsentService.ConsentState;
import com.serp.web.dto.StorefrontDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S3c - KVKK/ticari ileti rıza defteri (eklemeli), kayıtta rıza zorunluluğu, hesap anonimleştirme, veri indirme. */
@SpringBootTest
@Transactional
class StorefrontConsentServiceTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";
    private static final ClientInfo CLIENT = new ClientInfo("203.0.113.7", "Mozilla/5.0 (test)");

    @Autowired StorefrontAccountService accounts;
    @Autowired StorefrontConsentService consents;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService catalog;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    private StorefrontDto storefront(boolean publishLegal) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3C-" + (seq++));
        d.setName("Rıza Test Vitrini");
        d.setStorefrontType("B2C");
        StorefrontDto created = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, created.getId(), "TEST");
        if (publishLegal) {
            publishLegal(created.getId(), "Metin v1");
        }
        return created;
    }

    private void publishLegal(Long storefrontId, String body) {
        for (PageDto p : catalog.listPages(COMPANY, storefrontId)) {
            catalog.updatePage(COMPANY, p.id(), new PageDto(p.id(), p.storefrontId(), p.pageType(), p.slug(), p.title(), body, true, true, p.sortOrder(), p.isRequired()));
        }
    }

    private String email() {
        return "rica" + (seq++) + "@ornek.com";
    }

    @Test
    void registration_requiresMandatoryConsents_andOnlyOnPublishedLegalTexts() {
        StorefrontDto closed = storefront(false);
        StorefrontDto open = storefront(true);
        ConsentSubmission all = new ConsentSubmission(true, true, false, false, false);

        assertThatThrownBy(() -> accounts.register(COMPANY, open.getId(), email(), PASSWORD, "A", null, new ConsentSubmission(false, true, false, false, false), CLIENT))
                .hasMessageContaining("onaylamanız gerekir");
        assertThatThrownBy(() -> accounts.register(COMPANY, open.getId(), email(), PASSWORD, "A", null, new ConsentSubmission(true, false, true, true, true), CLIENT))
                .hasMessageContaining("onaylamanız gerekir"); // ticari ileti izni zorunlu onayın yerine geçmez
        assertThatThrownBy(() -> accounts.register(COMPANY, open.getId(), email(), PASSWORD, "A", null, null, CLIENT)).hasMessageContaining("onaylamanız gerekir");
        assertThatThrownBy(() -> accounts.register(COMPANY, closed.getId(), email(), PASSWORD, "A", null, all, CLIENT)).hasMessageContaining("henüz yayınlanmamış");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_accounts WHERE storefront_id IN (?, ?)", Integer.class, open.getId(), closed.getId())).isZero();
    }

    @Test
    void registration_recordsVersionedConsents_withoutPreTickedCommercialConsent() {
        StorefrontDto sf = storefront(true);
        String body = "Metin v1";
        Registration reg = accounts.register(COMPANY, sf.getId(), email(), PASSWORD, "Rıza", null, new ConsentSubmission(true, true, true, false, false), CLIENT);

        List<ConsentState> history = consents.history(reg.accountId());
        assertThat(history).extracting(c -> c.consentType() + ":" + c.channel() + ":" + c.granted())
                .containsExactly("MEMBERSHIP_TERMS:null:true", "KVKK_NOTICE:null:true", "COMMERCIAL_MESSAGE:EMAIL:true"); // SMS/ARAMA izni verilmedi → kayıt yok
        em.flush();
        Map<String, Object> row = jdbc.queryForMap("SELECT page_id, text_hash, source, ip_address, user_agent FROM storefront_consents WHERE account_id = ? AND consent_type = 'KVKK_NOTICE'", reg.accountId());
        assertThat(row.get("text_hash")).isEqualTo(StorefrontAccountService.sha256(body));
        assertThat(row.get("page_id")).isNotNull();
        assertThat(row.get("source")).isEqualTo("REGISTRATION");
        assertThat(row.get("ip_address")).isEqualTo("203.0.113.7");
        assertThat(consents.current(reg.accountId(), "COMMERCIAL_MESSAGE", "SMS")).isEmpty();

        // metin değişince yeni üyelik yeni sürümü kaydeder
        publishLegal(sf.getId(), "Metin v2 - güncel");
        Registration later = accounts.register(COMPANY, sf.getId(), email(), PASSWORD, "Sonra", null, new ConsentSubmission(true, true, false, false, false), CLIENT);
        assertThat(jdbc.queryForObject("SELECT text_hash FROM storefront_consents WHERE account_id = ? AND consent_type = 'MEMBERSHIP_TERMS'", String.class, later.accountId()))
                .isEqualTo(StorefrontAccountService.sha256("Metin v2 - güncel"));
    }

    @Test
    void commercialConsent_isChannelBased_appendOnlyHistory_andIdempotentWhenUnchanged() {
        StorefrontDto sf = storefront(true);
        Registration reg = accounts.register(COMPANY, sf.getId(), email(), PASSWORD, "K", null, new ConsentSubmission(true, true, false, false, false), CLIENT);

        consents.setCommercialConsent(COMPANY, sf.getId(), reg.accountId(), "SMS", true, "ACCOUNT_SETTINGS", CLIENT);
        consents.setCommercialConsent(COMPANY, sf.getId(), reg.accountId(), "SMS", true, "ACCOUNT_SETTINGS", CLIENT); // değişmedi → satır yok
        consents.setCommercialConsent(COMPANY, sf.getId(), reg.accountId(), "SMS", false, "ACCOUNT_SETTINGS", CLIENT);
        consents.setCommercialConsent(COMPANY, sf.getId(), reg.accountId(), "EMAIL", true, "ACCOUNT_SETTINGS", CLIENT);

        assertThat(consents.current(reg.accountId(), "COMMERCIAL_MESSAGE", "SMS")).contains(false);
        assertThat(consents.current(reg.accountId(), "COMMERCIAL_MESSAGE", "EMAIL")).contains(true);
        assertThat(consents.history(reg.accountId()).stream().filter(c -> "SMS".equals(c.channel())).toList()).hasSize(2); // verildi, geri alındı
        assertThat(consents.currentStates(reg.accountId())).extracting(c -> c.consentType() + ":" + c.channel() + ":" + c.granted())
                .containsExactlyInAnyOrder("KVKK_NOTICE:null:true", "MEMBERSHIP_TERMS:null:true", "COMMERCIAL_MESSAGE:SMS:false", "COMMERCIAL_MESSAGE:EMAIL:true");
        assertThatThrownBy(() -> consents.setCommercialConsent(COMPANY, sf.getId(), reg.accountId(), "FAX", true, "ACCOUNT_SETTINGS", CLIENT)).hasMessageContaining("kanal");
        assertThatThrownBy(() -> consents.setCommercialConsent(COMPANY, sf.getId(), reg.accountId(), null, true, "ACCOUNT_SETTINGS", CLIENT)).hasMessageContaining("kanal");
    }

    @Test
    void ledgerIsAppendOnly_onlyClientDataCanBeScrubbed_andPurgeIsTheOnlyBypass() {
        StorefrontDto sf = storefront(true);
        Registration reg = accounts.register(COMPANY, sf.getId(), email(), PASSWORD, "D", null, new ConsentSubmission(true, true, true, false, false), CLIENT);
        em.flush();

        assertRejected("UPDATE storefront_consents SET granted = FALSE WHERE account_id = " + reg.accountId());
        assertRejected("UPDATE storefront_consents SET text_hash = 'x' WHERE account_id = " + reg.accountId());
        assertRejected("UPDATE storefront_consents SET created_at = now() WHERE account_id = " + reg.accountId());
        assertRejected("DELETE FROM storefront_consents WHERE account_id = " + reg.accountId());
        assertThat(consents.history(reg.accountId())).hasSize(3);

        jdbc.update("UPDATE storefront_consents SET ip_address = NULL, user_agent = NULL WHERE account_id = ?", reg.accountId()); // izinli: kişisel veri temizliği
        jdbc.execute("SET LOCAL app.company_purge_in_progress = 'on'"); // şirket kalıcı silme bayrağı
        assertThat(jdbc.update("DELETE FROM storefront_consents WHERE account_id = ?", reg.accountId())).isEqualTo(3);
    }

    @Test
    void deleteAccount_anonymizesPersonalData_keepsConsentEvidence_blocksOpenOrders_andFreesTheEmail() {
        StorefrontDto sf = storefront(true);
        String mail = email();
        Registration reg = accounts.register(COMPANY, sf.getId(), mail, PASSWORD, "Silinecek Kişi", "05320000000", new ConsentSubmission(true, true, true, true, false), CLIENT);
        accounts.verifyEmail(sf.getId(), reg.verificationToken());
        var session = accounts.login(sf.getId(), mail, PASSWORD);

        Map<String, Object> export = accounts.exportData(COMPANY, reg.accountId());
        assertThat(export.toString()).contains(mail).contains("MEMBERSHIP_TERMS").doesNotContain("password").doesNotContain("totp");

        assertThatThrownBy(() -> accounts.deleteAccount(COMPANY, reg.accountId(), "yanlis")).hasMessageContaining("Parola hatalı");
        // devam eden sipariş varsa kapatılamaz
        em.flush();
        jdbc.update("UPDATE storefront_accounts SET customer_id = 4242 WHERE id = ?", reg.accountId());
        em.clear();
        Long orderId = jdbc.queryForObject("INSERT INTO channel_orders (company_id, storefront_id, source_channel, channel_order_no, customer_id, status, net_total, vat_total, shipping_fee, grand_total) "
                + "VALUES (?, ?, 'B2C', ?, 4242, 'RECEIVED', 1, 0, 0, 1) RETURNING id", Long.class, COMPANY, sf.getId(), "WEB-S3C-" + seq);
        assertThatThrownBy(() -> accounts.deleteAccount(COMPANY, reg.accountId(), PASSWORD)).hasMessageContaining("Devam eden sipariş");
        jdbc.update("UPDATE channel_orders SET status = 'PROCESSED' WHERE id = ?", orderId);

        accounts.deleteAccount(COMPANY, reg.accountId(), PASSWORD);
        em.flush();
        Map<String, Object> row = jdbc.queryForMap("SELECT email, full_name, phone, password_hash, status, customer_id FROM storefront_accounts WHERE id = ?", reg.accountId());
        assertThat(row.get("status")).isEqualTo("DELETED");
        assertThat((String) row.get("email")).startsWith("silindi-").endsWith("@anonim.invalid");
        assertThat(row.get("full_name")).isNull();
        assertThat(row.get("phone")).isNull();
        assertThat(row.get("password_hash")).isNull();
        assertThat(row.get("customer_id")).isEqualTo(4242L); // yasal saklama: cari bağlantısı kalır

        assertThat(accounts.authenticate(session.rawToken())).isEmpty();
        assertThatThrownBy(() -> accounts.login(sf.getId(), mail, PASSWORD)).hasMessageContaining("hatalı");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_account_tokens WHERE account_id = ?", Integer.class, reg.accountId())).isZero();
        assertThat(consents.history(reg.accountId())).hasSize(4); // ispat satırları duruyor
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storefront_consents WHERE account_id = ? AND (ip_address IS NOT NULL OR user_agent IS NOT NULL)", Integer.class, reg.accountId())).isZero();

        Registration again = accounts.register(COMPANY, sf.getId(), mail, PASSWORD, "Yeni Hesap", null, new ConsentSubmission(true, true, false, false, false), CLIENT);
        assertThat(again.accountId()).isNotEqualTo(reg.accountId()); // aynı e-posta yeniden kullanılabilir
        assertThatThrownBy(() -> accounts.exportData(COMPANY, reg.accountId())).hasMessageContaining("Hesap bulunamadı");
    }

    @Test
    void b2bUsersCannotSelfDelete() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3C-B2B-" + (seq++));
        d.setName("Bayi");
        d.setStorefrontType("B2B");
        StorefrontDto b2b = storefronts.create(COMPANY, d);
        var sf = storefronts.get(COMPANY, b2b.getId());
        assertThat(sf.getStorefrontType()).isEqualTo("B2B");
        var entity = jdbc.queryForObject("SELECT id FROM storefronts WHERE id = ?", Long.class, b2b.getId());
        jdbc.update("INSERT INTO storefront_accounts (company_id, storefront_id, account_type, email, password_hash, status, dealer_role, customer_id) VALUES (?, ?, 'B2B_USER', ?, ?, 'ACTIVE', 'ADMIN', 1)",
                COMPANY, entity, email(), "$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ01234");
        Long accountId = jdbc.queryForObject("SELECT max(id) FROM storefront_accounts", Long.class);
        assertThatThrownBy(() -> accounts.deleteAccount(COMPANY, accountId, "x")).hasMessageContaining("kurum tarafından yönetilir");
    }

    /** Beklenen hata sonrası işlem iptal olmasın diye savepoint kullanır. */
    private void assertRejected(String sql) {
        jdbc.execute("SAVEPOINT guard");
        assertThatThrownBy(() -> jdbc.execute(sql)).hasMessageContaining("eklemeli ispat defteri");
        jdbc.execute("ROLLBACK TO SAVEPOINT guard");
    }
}
