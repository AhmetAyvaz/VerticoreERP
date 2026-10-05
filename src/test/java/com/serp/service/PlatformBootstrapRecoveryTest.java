package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.domain.user.UserStatus;
import com.serp.repository.CompanyRepository;
import com.serp.repository.UserRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

/** Superadmin kurtarma: varsayılan KAPALI (mevcut hesaba dokunmaz); reset=true parolayı/kilidi/durumu düzeltir, resetTotp ayrıca 2FA'yı sıfırlar. */
@SpringBootTest
@Transactional
class PlatformBootstrapRecoveryTest {

    @Autowired UserRepository users;
    @Autowired CompanyRepository companies;
    @Autowired PasswordEncoder encoder;

    private User broken() {
        User u = new User();
        u.setUsername("kurtar_" + System.nanoTime() % 100000);
        u.setFullName("Kurtarma Deneme");
        u.setCompanyId(companies.findAll().get(0).getId());
        u.setRole(UserRole.ADMIN);
        u.setPasswordHash(encoder.encode("eski-parola"));
        u.setStatus(UserStatus.INACTIVE);
        u.setIsActive(false);
        u.setFailedLoginAttempts(7);
        u.setLockedUntil(LocalDateTime.now().plusHours(1));
        u.setTotpEnabled(true);
        u.setTotpSecret("SECRET");
        u.setCreatedAt(LocalDateTime.now());
        return users.saveAndFlush(u);
    }

    @Test
    void withoutResetFlag_existingAccountIsNeverTouched() {
        User u = broken();
        new PlatformBootstrapRunner(users, companies, encoder, u.getUsername(), "Yeni-Parola-1!", false, false).run(null);
        User after = users.findById(u.getId()).orElseThrow();
        assertThat(encoder.matches("eski-parola", after.getPasswordHash())).isTrue();
        assertThat(after.getIsActive()).isFalse();
        assertThat(after.getTotpEnabled()).isTrue();
    }

    @Test
    void resetFlag_fixesPasswordStatusAndLock_keepsTotpUnlessAsked() {
        User u = broken();
        new PlatformBootstrapRunner(users, companies, encoder, u.getUsername(), "Yeni-Parola-1!", true, false).run(null);
        User after = users.findById(u.getId()).orElseThrow();
        assertThat(encoder.matches("Yeni-Parola-1!", after.getPasswordHash())).isTrue();
        assertThat(after.getIsActive()).isTrue();
        assertThat(after.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(after.getIsPlatformAdmin()).isTrue();
        assertThat(after.getPlatformOnly()).isTrue();
        assertThat(after.getFailedLoginAttempts()).isZero();
        assertThat(after.getLockedUntil()).isNull();
        assertThat(after.getTotpEnabled()).isTrue(); // 2FA ayrı bayrakla sıfırlanır

        new PlatformBootstrapRunner(users, companies, encoder, u.getUsername(), "Yeni-Parola-1!", true, true).run(null);
        User cleared = users.findById(u.getId()).orElseThrow();
        assertThat(cleared.getTotpEnabled()).isFalse();
        assertThat(cleared.getTotpSecret()).isNull();
    }
}
