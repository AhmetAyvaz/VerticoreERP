package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.domain.user.UserStatus;
import com.serp.repository.UserRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.InvalidCredentialsException;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ForbiddenOperationException;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * test.md SIS-01 - yeni şirket + ilk yönetici oluşturulunca davet bağlantısı API'de hep {@code null} dönüyordu ve
 * platform yöneticisinin bağlantıya ulaşacak hiçbir yolu yoktu (şirket kullanılamıyordu). Uçtan uca: şirket aç →
 * dönen token ile daveti kabul et → giriş yapılabilir (ACTIVE); bağlantı kaybolursa platform yöneticisi yeniler.
 */
@SpringBootTest
@Transactional
class PlatformCompanyInviteIntegrationTest {

    /** V165: company 1'in "admin" kullanıcısı platform yöneticisidir. */
    private static final Long PLATFORM_ADMIN_ID = 1L;
    private static final String STRONG_PASSWORD = "Qa!Str0ngPassw0rd#2026";

    @Autowired PlatformAdminController platformAdminController;
    @Autowired AuthController authController;
    @Autowired UserRepository userRepository;

    private final long seq = System.nanoTime() % 1_000_000;

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    private void authAsPlatformAdmin() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(PLATFORM_ADMIN_ID, 1L, "admin", UserRole.ADMIN, 0L, AuthenticatedPrincipal.PLATFORM), "x", List.of()));
    }

    private com.serp.service.CompanyProvisioningService.ProvisionResult createCompany(String adminUsername) {
        CompanyProfileDto profile = new CompanyProfileDto();
        profile.setName("SIS-01 Test A.Ş. " + seq);
        return platformAdminController.createCompany(
                new PlatformAdminController.CreateCompanyRequest(profile, "İlk Yönetici", adminUsername, null, null, null, null));
    }

    @Test
    void createCompany_returnsInviteToken_thatActivatesTheFirstAdmin() {
        authAsPlatformAdmin();
        String username = "sis01a_" + seq;
        var result = createCompany(username);

        assertThat(result.inviteToken()).isNotBlank();
        assertThat(result.inviteTokenExpiresAt()).isNotNull();
        User admin = userRepository.findById(result.adminUser().getId()).orElseThrow();
        assertThat(admin.getInviteToken()).isEqualTo(result.inviteToken());
        assertThat(admin.getStatus()).isEqualTo(UserStatus.INVITED);

        CompanyProfileDto summary = platformAdminController.getCompany(result.company().getId());
        assertThat(summary.getPendingInviteUsername()).isEqualTo(username);
        assertThat(summary.getPendingInviteExpired()).isFalse();

        authController.acceptInvite(Map.of("token", result.inviteToken(), "password", STRONG_PASSWORD));

        User activated = userRepository.findById(admin.getId()).orElseThrow();
        assertThat(activated.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(activated.getInviteToken()).isNull();
        assertThat(platformAdminController.getCompany(result.company().getId()).getPendingInviteUsername()).isNull();
    }

    @Test
    void reinviteAdmin_issuesNewLink_oldLinkStopsWorking_andRefusesAfterAcceptance() {
        authAsPlatformAdmin();
        var result = createCompany("sis01b_" + seq);
        Long companyId = result.company().getId();

        var reissued = platformAdminController.reinviteAdmin(companyId);
        assertThat(reissued.username()).isEqualTo("sis01b_" + seq);
        assertThat(reissued.inviteToken()).isNotBlank().isNotEqualTo(result.inviteToken());

        assertThatThrownBy(() -> authController.acceptInvite(Map.of("token", result.inviteToken(), "password", STRONG_PASSWORD)))
                .isInstanceOf(InvalidCredentialsException.class);
        authController.acceptInvite(Map.of("token", reissued.inviteToken(), "password", STRONG_PASSWORD));

        assertThatThrownBy(() -> platformAdminController.reinviteAdmin(companyId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("daveti bekleyen kullanıcı yok");
    }

    @Test
    void reinviteAdmin_requiresPlatformAdmin() {
        authAsPlatformAdmin();
        Long companyId = createCompany("sis01c_" + seq).company().getId();

        User companyAdmin = new User();
        companyAdmin.setCompanyId(1L);
        companyAdmin.setUsername("sis01-nonplatform-" + seq);
        companyAdmin.setRole(UserRole.ADMIN);
        companyAdmin.setPasswordHash("x");
        companyAdmin.setIsActive(true);
        companyAdmin.setIsPlatformAdmin(false);
        companyAdmin = userRepository.saveAndFlush(companyAdmin);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(companyAdmin.getId(), 1L, companyAdmin.getUsername(), UserRole.ADMIN, 0L),
                "x", List.of()));

        assertThatThrownBy(() -> platformAdminController.reinviteAdmin(companyId))
                .isInstanceOf(ForbiddenOperationException.class);
    }
}
