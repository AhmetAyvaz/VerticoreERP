package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.user.UserRole;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.dto.CreateSystemParameterRequest;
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
 * bkz. test.md FP-02 (parametre girdi dogrulama) + SEC-01 (sir maskeleme).
 */
@SpringBootTest
@Transactional
class SystemParameterControllerValidationTest {

    private static final Long COMPANY = 1L;

    @Autowired SystemParameterController controller;
    @Autowired SystemParameterRepository repo;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    private SystemParameter seed(String key, ParameterDataType type, String value, String enumOptions) {
        SystemParameter sp = repo.findByCompanyIdAndParamKey(COMPANY, key).orElseGet(SystemParameter::new);
        sp.setCompanyId(COMPANY);
        sp.setParamKey(key);
        sp.setParamValue(value);
        sp.setDataType(type);
        sp.setModule("SYSTEM");
        sp.setEnumOptions(enumOptions);
        return repo.saveAndFlush(sp);
    }

    @Test
    void update_rejectsValueOutsideEnumOptions() {
        authenticate();
        seed("TEST_ENUM_PARAM", ParameterDataType.ENUM, "ALLOW", "ALLOW,WARN_AND_ALLOW,BLOCK");

        assertThatThrownBy(() -> controller.update("TEST_ENUM_PARAM", Map.of("value", "BANANA")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void update_rejectsNonNumericDecimal() {
        authenticate();
        seed("TEST_DECIMAL_PARAM", ParameterDataType.DECIMAL, "7000", null);

        assertThatThrownBy(() -> controller.update("TEST_DECIMAL_PARAM", Map.of("value", "not-a-number")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void update_acceptsValidEnumValue() {
        authenticate();
        seed("TEST_ENUM_PARAM2", ParameterDataType.ENUM, "ALLOW", "ALLOW,WARN_AND_ALLOW,BLOCK");

        var resp = controller.update("TEST_ENUM_PARAM2", Map.of("value", "BLOCK"));
        assertThat(resp.getBody().getParamValue()).isEqualTo("BLOCK");
    }

    @Test
    void create_rejectsKeyNotInCatalog() {
        authenticate();
        CreateSystemParameterRequest req = new CreateSystemParameterRequest();
        req.setParamKey("TEST_FAKE_KEY_" + System.nanoTime());

        // bkz. test.md FP-01 - serbest key yaratma kaldırıldı; yalnız katalog key'i materialize edilir
        assertThatThrownBy(() -> controller.create("SYSTEM", req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Bilinmeyen parametre");
    }

    @Test
    void listAll_masksSecretValues() {
        authenticate();
        seed("TEST_SECRET_PASSWORD", ParameterDataType.STRING, "super-secret-value", null);

        var dto = controller.listAll().stream()
                .filter(d -> d.getParamKey().equals("TEST_SECRET_PASSWORD"))
                .findFirst().orElseThrow();

        assertThat(dto.getParamValue()).isEqualTo(SystemParameterController.SECRET_MASK);
        assertThat(dto.isSecretMasked()).isTrue();
    }

    @Test
    void update_keepsExistingSecret_whenMaskResubmitted() {
        authenticate();
        seed("TEST_SECRET_API_KEY", ParameterDataType.STRING, "real-key-123", null);

        controller.update("TEST_SECRET_API_KEY", Map.of("value", SystemParameterController.SECRET_MASK));

        assertThat(repo.findByCompanyIdAndParamKey(COMPANY, "TEST_SECRET_API_KEY").orElseThrow().getParamValue())
                .isEqualTo("real-key-123");
    }

    @Test
    void deadParameters_areMarkedInactive_byV136() {
        authenticate();
        // bkz. test.md FP-04 + V136 - kod akisinda okunmayan parametreler "Henuz Aktif Degil".
        var byKey = controller.listAll().stream()
                .collect(java.util.stream.Collectors.toMap(d -> d.getParamKey(), d -> d, (a, b) -> a));

        for (String dead : List.of("INV_MULTI_WAREHOUSE_ENABLED", "SYS_COMPANY_MODE",
                "ACCT_CORPORATE_TAX_RATE", "SALES_RETURN_DOCUMENT_MODE", "EFATURA_PROVIDER")) {
            if (byKey.containsKey(dead)) {
                assertThat(byKey.get(dead).getIsActiveLogic())
                        .as("%s olu parametre pasif olmali", dead)
                        .isFalse();
            }
        }
        // SEC_SESSION_TIMEOUT_MINUTES olu DEGIL (FE oturum zaman asimi) - dokunulmamis.
        if (byKey.containsKey("SEC_SESSION_TIMEOUT_MINUTES")) {
            assertThat(byKey.get("SEC_SESSION_TIMEOUT_MINUTES").getIsActiveLogic()).isNotEqualTo(Boolean.FALSE);
        }
    }

    @Test
    void update_replacesSecret_whenNewValueProvided() {
        authenticate();
        seed("TEST_SECRET_API_KEY2", ParameterDataType.STRING, "old-key", null);

        controller.update("TEST_SECRET_API_KEY2", Map.of("value", "new-key"));

        assertThat(repo.findByCompanyIdAndParamKey(COMPANY, "TEST_SECRET_API_KEY2").orElseThrow().getParamValue())
                .isEqualTo("new-key");
    }
}
