package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.user.UserRole;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.BusinessRuleViolationException;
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
 * bkz. test.md KAT-POS-06 - POS modülü ({@code POS_ENABLED=false}) kapalıyken sıcak-satış fişi
 * {@code PosReceiptService}'te zaten reddediliyordu ama POS vardiyası AÇILABİLİYORDU
 * (toggle tutarsızlığı). Vardiya açılışı da aynı parametreye tabi olmalı.
 */
@SpringBootTest
@Transactional
class PosShiftModuleToggleTest {

    private static final Long COMPANY = 1L;

    @Autowired PosShiftController posShiftController;
    @Autowired SystemParameterRepository systemParameterRepository;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        setParam("POS_ENABLED", "true");
    }

    private void setParam(String key, String value) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresentOrElse(
                sp -> { sp.setParamValue(value); systemParameterRepository.saveAndFlush(sp); },
                () -> {
                    SystemParameter sp = new SystemParameter();
                    sp.setCompanyId(COMPANY);
                    sp.setParamKey(key);
                    sp.setParamValue(value);
                    sp.setDataType(ParameterDataType.STRING);
                    sp.setModule("SALES");
                    systemParameterRepository.saveAndFlush(sp);
                });
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @Test
    void openShift_rejected_whenPosModuleDisabled() {
        authenticate();
        setParam("POS_ENABLED", "false");

        assertThatThrownBy(() -> posShiftController.open(Map.of("openingFloat", "500")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("POS Terminali modülü");
    }

    @Test
    void openShift_notBlockedByModuleToggle_whenPosModuleEnabled() {
        authenticate();
        setParam("POS_ENABLED", "true");

        // Paylaşılan DB'de bu kasiyerin zaten açık bir vardiyası olabilir; önemli olan
        // engelin (varsa) "modül kapalı" DEĞİL, "zaten açık vardiya" olması.
        try {
            var shift = posShiftController.open(Map.of("openingFloat", "0"));
            assertThat(shift.getStatus()).isEqualTo("OPEN");
        } catch (BusinessRuleViolationException e) {
            assertThat(e.getMessage()).doesNotContain("modülü bu şirket için kapalı");
        }
    }
}
