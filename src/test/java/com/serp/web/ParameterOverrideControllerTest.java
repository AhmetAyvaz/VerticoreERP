package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.dto.CreateParameterOverrideRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. test.md FP-01 FAZ 2 - override uç noktası sözleşmesi (DELETE yok, close var). */
@SpringBootTest
@Transactional
class ParameterOverrideControllerTest {

    private static final Long COMPANY = 1L;
    private static final String KEY = "INV_ALLOW_NEGATIVE_STOCK";

    @Autowired ParameterOverrideController controller;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void auth() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @Test
    void createListCloseHistory() {
        auth();
        CreateParameterOverrideRequest req = new CreateParameterOverrideRequest();
        req.setScopeType("WAREHOUSE");
        req.setScopeId(101L);
        req.setValue("BLOCK");
        var created = controller.create(KEY, req).getBody();
        assertThat(created).isNotNull();
        assertThat(created.isOpen()).isTrue();

        assertThat(controller.listOpen(KEY)).anyMatch(o -> o.getId().equals(created.getId()));

        controller.close(KEY, created.getId());
        assertThat(controller.listOpen(KEY)).noneMatch(o -> o.getId().equals(created.getId()));
        assertThat(controller.history(KEY)).anyMatch(o -> o.getId().equals(created.getId()) && !o.isOpen());
    }

    @Test
    void editUpdatesValueWithVersion() {
        auth();
        CreateParameterOverrideRequest req = new CreateParameterOverrideRequest();
        req.setScopeType("WAREHOUSE");
        req.setScopeId(202L);
        req.setValue("BLOCK");
        var created = controller.create(KEY, req).getBody();

        var edited = controller.edit(KEY, created.getId(),
                Map.of("value", "ALLOW", "version", created.getVersion()));
        assertThat(edited.getParamValue()).isEqualTo("ALLOW");
    }
}
