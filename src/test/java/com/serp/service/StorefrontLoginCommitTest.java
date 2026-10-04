package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.service.StorefrontAccountService.Registration;
import com.serp.web.dto.StorefrontDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * bkz. Faz S / S3a - İŞLEMSİZ test (gerçek commit): hatalı giriş sayacı hata fırlatılsa bile KALICI olmalı, aksi halde kilit hiç devreye girmez.
 * {@code @Transactional} bir test dış işlemi paylaştığı için bunu gösteremez; bu yüzden veriyi kendisi temizler.
 */
@SpringBootTest
class StorefrontLoginCommitTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";

    @Autowired StorefrontAccountService service;
    @Autowired StorefrontService storefronts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired JdbcTemplate jdbc;

    @Test
    void failedAttemptsPersistAndLockTheAccount_evenThoughLoginThrows() {
        List<String> previousTypes = entitlements.allowedStorefrontTypes(COMPANY);
        Long storefrontId = null;
        try {
            entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
            StorefrontDto d = new StorefrontDto();
            d.setCode("S3A-COMMIT-" + (System.nanoTime() % 1_000_000));
            d.setName("Commit Test Vitrini");
            d.setStorefrontType("B2C");
            storefrontId = storefronts.create(COMPANY, d).getId();
            storefronts.setStatusByPlatform(COMPANY, storefrontId, "TEST");

            String mail = "kilit" + System.nanoTime() + "@ornek.com";
            Registration reg = service.registerMember(COMPANY, storefrontId, mail, PASSWORD, "Kilit Testi", null);
            service.verifyEmail(storefrontId, reg.verificationToken());

            Long sf = storefrontId;
            for (int i = 1; i < StorefrontAccountService.MAX_FAILED_ATTEMPTS; i++) {
                assertThatThrownBy(() -> service.login(sf, mail, "Yanlis-Parola-12")).hasMessageContaining("hatalı");
                assertThat(jdbc.queryForObject("SELECT failed_attempts FROM storefront_accounts WHERE id = ?", Integer.class, reg.accountId())).isEqualTo(i);
            }
            assertThatThrownBy(() -> service.login(sf, mail, "Yanlis-Parola-12")).hasMessageContaining("hatalı");
            assertThat(jdbc.queryForObject("SELECT locked_until IS NOT NULL FROM storefront_accounts WHERE id = ?", Boolean.class, reg.accountId())).isTrue();
            assertThatThrownBy(() -> service.login(sf, mail, PASSWORD)).hasMessageContaining("kilitlendi");
        } finally {
            if (storefrontId != null) {
                jdbc.update("DELETE FROM storefront_sessions WHERE storefront_id = ?", storefrontId);
                jdbc.update("DELETE FROM storefront_account_tokens WHERE account_id IN (SELECT id FROM storefront_accounts WHERE storefront_id = ?)", storefrontId);
                jdbc.update("DELETE FROM storefront_accounts WHERE storefront_id = ?", storefrontId);
                jdbc.update("DELETE FROM storefront_pages WHERE storefront_id = ?", storefrontId);
                jdbc.update("DELETE FROM storefronts WHERE id = ?", storefrontId);
            }
            entitlements.setAllowedStorefrontTypes(COMPANY, previousTypes.contains("B2B"), previousTypes.contains("B2C"));
        }
    }
}
