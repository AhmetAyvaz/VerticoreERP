package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.dto.NumeratorDto;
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
 * bkz. kullanıcı direktifi - "Sistem" modülü şirket tarafından kaldırılır, Numaratör de dahil
 * bu ayarlar yalnızca platform panelinden (Şirketler > Yönet > Yapılandırma) yönetilir; hiçbir
 * "şirkete girme" (config-access session) olmadan, doğrudan companyId parametreli uçlarla.
 */
@SpringBootTest
@Transactional
class PlatformNumeratorTest {

    @Autowired PlatformAdminController controller;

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
    void platformAdminCanManageCompanyNumeratorsWithoutEnteringCompany() {
        // bkz. AuditLogService.record REQUIRES_NEW görünürlük tuzağı (bkz. TemplateCompanyTest) -
        // taze oluşturulan bir şirket bu testte hemen hedeflenmez; zaten commit'li şirket 1 kullanılır.
        Long companyId = 1L;
        List<NumeratorDto> cloned = controller.companyNumerators(companyId);
        assertTrue(cloned.size() > 0);
        NumeratorDto existing = cloned.get(0);
        existing.setLabel(existing.getLabel() + " (platform güncel)");
        NumeratorDto updated = controller.updateCompanyNumerator(companyId, existing.getId(), existing);
        assertEquals(existing.getLabel(), updated.getLabel());

        assertTrue(controller.companyNumerators(companyId).stream()
                .anyMatch(n -> n.getId().equals(existing.getId()) && n.getLabel().equals(existing.getLabel())));
    }
}
