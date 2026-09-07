package com.serp.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. test.md FP-01 FAZ 3 - katalog REQUIRES/CONFLICTS kurallarının iki yönlü uygulanması. */
@SpringBootTest
@Transactional
class ParameterConstraintCheckerTest {

    private static final Long COMPANY = 1L;
    private static final String MOMENT = "SALES_INV_STOCK_DEDUCT_MOMENT";
    private static final String OPEN_DN = "SALES_OPEN_DELIVERY_NOTE_ENABLED";

    @Autowired ParameterConstraintChecker checker;
    @Autowired SystemParameterRepository repo;

    private void set(String key, String value) {
        SystemParameter sp = repo.findByCompanyIdAndParamKey(COMPANY, key).orElseGet(() -> {
            SystemParameter n = new SystemParameter();
            n.setCompanyId(COMPANY);
            n.setParamKey(key);
            n.setModule("SALES");
            return n;
        });
        sp.setParamValue(value);
        repo.saveAndFlush(sp);
    }

    @Test
    void forward_momentOnDeliveryNote_requiresOpenDeliveryNoteEnabled() {
        set(OPEN_DN, "false");
        assertThatThrownBy(() -> checker.check(COMPANY, MOMENT, "ON_DELIVERY_NOTE"))
                .isInstanceOf(BusinessRuleViolationException.class);

        set(OPEN_DN, "true");
        assertThatCode(() -> checker.check(COMPANY, MOMENT, "ON_DELIVERY_NOTE")).doesNotThrowAnyException();
    }

    @Test
    void reverse_disablingOpenDeliveryNote_rejectedWhenMomentDependsOnIt() {
        set("SALES_VAN_SALES_DOCUMENT_TYPE", "DIRECT_INVOICE"); // diğer bağımlıyı devre dışı bırak
        set(MOMENT, "ON_DELIVERY_NOTE");
        assertThatThrownBy(() -> checker.check(COMPANY, OPEN_DN, "false"))
                .isInstanceOf(BusinessRuleViolationException.class);

        // hiçbir tüketici açık irsaliyeye bağımlı değilse serbest
        set(MOMENT, "ON_APPROVE");
        assertThatCode(() -> checker.check(COMPANY, OPEN_DN, "false")).doesNotThrowAnyException();
    }

    @Test
    void unrelatedParameter_noConstraint() {
        assertThatCode(() -> checker.check(COMPANY, "SALES_TX_DEFAULT_DATE_RANGE", "THIS_MONTH"))
                .doesNotThrowAnyException();
    }
}
