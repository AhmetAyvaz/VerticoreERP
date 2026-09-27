package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.domain.user.UserRole;
import com.serp.repository.RoleRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Şablon Şirket: herhangi bir şirket "şablon" işaretlenir, yeni şirket kurulurken o şirketten (roller, hesap
 * planı, master data, numaratör, belge şablonları) TAM klonlanır - destek oturumu gerekmez.
 *
 * <p>Testler mevcut, zaten commit'li şirket 1'i (V289 ile is_template=true) hedefler; yeni oluşturulan bir
 * şirketi AYNI @Transactional test içinde hemen işaretlemek/hedeflemek denenmez - AuditLogService.record
 * REQUIRES_NEW ile çalışır (audit trail, ana işlem geri alınsa bile kalıcı olsun diye) ve o taze şirket satırı
 * henüz commit edilmediğinden ayrı işlemden görünmez, yapay bir FK ihlaline yol açar.
 */
@SpringBootTest
@Transactional
class TemplateCompanyTest {

    @Autowired PlatformAdminController controller;
    @Autowired RoleRepository roleRepository;

    @BeforeEach
    void authAsPlatformAdmin() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, 1L, "admin", UserRole.ADMIN, 0L, AuthenticatedPrincipal.PLATFORM), "x", List.of()));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void company1IsTemplateByDefaultAndListedInTemplateCompanies() {
        assertTrue(controller.templateCompanies().stream().anyMatch(t -> t.id().equals(1L)));
    }

    @Test
    void unmarkingAndRemarkingTemplateWorks() {
        controller.setTemplate(1L, new PlatformAdminController.SetTemplateRequest(false));
        assertTrue(controller.templateCompanies().stream().noneMatch(t -> t.id().equals(1L)));
        controller.setTemplate(1L, new PlatformAdminController.SetTemplateRequest(true));
        assertTrue(controller.templateCompanies().stream().anyMatch(t -> t.id().equals(1L)));
    }

    @Test
    void creatingCompanyFromChosenTemplateClonesItsData() {
        CompanyProfileDto childProfile = new CompanyProfileDto();
        childProfile.setName("Klon Şirket A.Ş. " + System.nanoTime());
        var child = controller.createCompany(new PlatformAdminController.CreateCompanyRequest(
                childProfile, "Yönetici", "klonsirket" + (System.nanoTime() % 1_000_000), null, null, null, 1L));

        // Yalnızca gerçek sistem rolleri (is_system=true) klonlanır - şablon şirketteki özel/test rolleri değil
        // (bkz. CompanyProvisioningService#cloneRoles sınıf yorumu).
        long templateSystemRoleCount = roleRepository.findByCompanyIdOrderByNameAsc(1L).stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsSystem())).count();
        long childRoleCount = roleRepository.findByCompanyIdOrderByNameAsc(child.company().getId()).size();
        assertTrue(templateSystemRoleCount > 0);
        assertEquals(templateSystemRoleCount, childRoleCount);
    }
}
