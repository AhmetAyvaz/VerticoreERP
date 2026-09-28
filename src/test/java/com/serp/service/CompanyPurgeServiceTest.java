package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.web.dto.CompanyProfileDto;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Yeni açılan (klonlanmış varsayılan verili) şirket dışa aktarılır ve kalıcı silinir; ana şirketin verisine dokunulmaz.
 * Test işlemi geri alındığı için geliştirme veritabanı etkilenmez.
 */
@SpringBootTest
@Transactional
class CompanyPurgeServiceTest {

    @Autowired CompanyProvisioningService provisioning;
    @Autowired CompanyExportService exportService;
    @Autowired CompanyPurgeService purgeService;
    @Autowired JdbcTemplate jdbc;

    private Long newCompany(String name) {
        CompanyProfileDto profile = new CompanyProfileDto();
        profile.setName(name);
        return provisioning.createCompany(1L, profile, "Silinecek Yönetici", "purge" + (System.nanoTime() % 1_000_000)).company().getId();
    }

    @Test
    void purgeRequiresClosedExportedWaitedAndConfirmedCompany() {
        Long id = newCompany("Silme Test A.Ş.");
        assertThrows(BusinessRuleViolationException.class, () -> purgeService.purge(id, "Silme Test A.Ş.", "gerekçe yeterince uzun", null)); // açık şirket
        jdbc.update("UPDATE companies SET status = 'CLOSED' WHERE id = ?", id);
        assertThrows(BusinessRuleViolationException.class, () -> purgeService.purge(id, "Silme Test A.Ş.", "gerekçe yeterince uzun", null)); // dışa aktarma yok
        purgeService.markExported(id);
        purgeService.startOffboarding(id, 30);
        assertThrows(BusinessRuleViolationException.class, () -> purgeService.purge(id, "Silme Test A.Ş.", "gerekçe yeterince uzun", null)); // bekleme dolmadı
        jdbc.update("UPDATE companies SET delete_after = ? WHERE id = ?", LocalDate.now().minusDays(1), id);
        assertThrows(BusinessRuleViolationException.class, () -> purgeService.purge(id, "Yanlış Unvan", "gerekçe yeterince uzun", null)); // unvan uyuşmuyor
    }

    @Test
    void exportExcludesSecretsThenPurgeRemovesCompanyAndKeepsOthers() throws Exception {
        long mainUsersBefore = jdbc.queryForObject("SELECT COUNT(*) FROM chart_of_accounts WHERE company_id = 1", Long.class);
        Long id = newCompany("Silme Test A.Ş.");

        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        var counts = exportService.export(id, zip);
        assertTrue(counts.containsKey("companies") && counts.get("companies") == 1);
        assertTrue(!counts.containsKey("users") && !counts.containsKey("integration_configs"));
        assertTrue(zip.size() > 100);

        jdbc.update("UPDATE companies SET status = 'CLOSED' WHERE id = ?", id);
        purgeService.markExported(id);
        purgeService.startOffboarding(id, 0);

        var cert = purgeService.purge(id, "Silme Test A.Ş.", "Müşteri sözleşmeyi sonlandırdı, talep no 1", null);

        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM companies WHERE id = ?", Long.class, id));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM chart_of_accounts WHERE company_id = ?", Long.class, id));
        assertEquals(mainUsersBefore, jdbc.queryForObject("SELECT COUNT(*) FROM chart_of_accounts WHERE company_id = 1", Long.class));
        assertTrue(cert.totalRows() > 0 && cert.sha256().length() == 64 && cert.tableCounts().containsKey("companies"));
        // sertifika JSON olarak dönerken (API yanıtı) sayaçlar Long olmalı; Integer kalırsa yanıt 500 verir
        cert.tableCounts().values().forEach(v -> assertTrue(((Object) v) instanceof Long));
        assertTrue(new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules().writeValueAsString(cert).contains("companies"));
    }
}
