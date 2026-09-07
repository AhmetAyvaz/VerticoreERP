package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md FP-01 - eski/bozuk bir sayısal satır {@code getInteger/getLong/getBigDecimal}
 * çağrısında 500'e yol açmamalı; sessizce varsayılana düşmeli.
 */
@SpringBootTest
@Transactional
class SystemParameterServiceHardeningTest {

    private static final Long COMPANY = 1L;

    @Autowired SystemParameterService service;
    @Autowired SystemParameterRepository repo;

    private void seedRaw(String key, ParameterDataType type, String value) {
        SystemParameter sp = repo.findByCompanyIdAndParamKey(COMPANY, key).orElseGet(SystemParameter::new);
        sp.setCompanyId(COMPANY);
        sp.setParamKey(key);
        sp.setDataType(type);
        sp.setModule("SYSTEM");
        sp.setParamValue(value);
        repo.saveAndFlush(sp);
    }

    @Test
    void malformedInteger_returnsDefault() {
        seedRaw("TEST_HARDEN_INT", ParameterDataType.INTEGER, "not-a-number");
        assertThat(service.getInteger(COMPANY, "TEST_HARDEN_INT", 42)).isEqualTo(42);
    }

    @Test
    void malformedLong_returnsNull() {
        seedRaw("TEST_HARDEN_LONG", ParameterDataType.INTEGER, "xx");
        assertThat(service.getLong(COMPANY, "TEST_HARDEN_LONG")).isNull();
    }

    @Test
    void malformedDecimal_returnsDefault() {
        seedRaw("TEST_HARDEN_DEC", ParameterDataType.DECIMAL, "abc");
        assertThat(service.getBigDecimal(COMPANY, "TEST_HARDEN_DEC", new BigDecimal("7.5")))
                .isEqualByComparingTo("7.5");
    }
}
