package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.user.UserRole;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.SecretCrypto;
import com.serp.service.SystemParameterService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. test.md SEC-01-R - sır parametreleri at-rest AES-GCM ile şifreli saklanır, okurken şeffaf çözülür. */
@SpringBootTest
@Transactional
class SystemParameterSecretAtRestTest {

    private static final Long COMPANY = 1L;
    private static final String KEY = "SMTP_PASSWORD";

    @Autowired SystemParameterController controller;
    @Autowired SystemParameterService systemParameterService;
    @Autowired SystemParameterRepository repo;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void auth() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @Test
    void update_encryptsSecretAtRest_butServiceReturnsPlaintext() {
        auth();
        SystemParameter row = repo.findByCompanyIdAndParamKey(COMPANY, KEY).orElseGet(() -> {
            SystemParameter n = new SystemParameter();
            n.setCompanyId(COMPANY);
            n.setParamKey(KEY);
            n.setModule("SYSTEM");
            n.setDataType(com.serp.domain.parameter.ParameterDataType.STRING);
            n.setParamValue("");
            return repo.saveAndFlush(n);
        });

        controller.update(KEY, Map.of("value", "sup3r-s3cret-pw"));

        // DB'de düz metin DEĞİL
        String stored = repo.findByCompanyIdAndParamKey(COMPANY, KEY).orElseThrow().getParamValue();
        assertThat(stored).startsWith(SecretCrypto.PREFIX);
        assertThat(stored).doesNotContain("sup3r-s3cret-pw");

        // servis okurken düz metin döner (143 çağrı yeri değişmeden çalışır)
        assertThat(systemParameterService.getString(COMPANY, KEY, null)).isEqualTo("sup3r-s3cret-pw");

        // DTO hâlâ maskeler
        var dto = controller.listByModule("SYSTEM").stream().filter(d -> d.getParamKey().equals(KEY)).findFirst().orElseThrow();
        assertThat(dto.getParamValue()).isEqualTo("********");
        assertThat(dto.isSecretMasked()).isTrue();
    }

    @Test
    void update_maskEcho_keepsExistingEncryptedSecret() {
        auth();
        controller.update(KEY, Map.of("value", "first-value"));
        String afterFirst = repo.findByCompanyIdAndParamKey(COMPANY, KEY).orElseThrow().getParamValue();

        // kullanıcı maskeyi geri gönderir → mevcut (şifreli) değer korunur
        controller.update(KEY, Map.of("value", "********"));
        assertThat(repo.findByCompanyIdAndParamKey(COMPANY, KEY).orElseThrow().getParamValue()).isEqualTo(afterFirst);
        assertThat(systemParameterService.getString(COMPANY, KEY, null)).isEqualTo("first-value");
    }
}
