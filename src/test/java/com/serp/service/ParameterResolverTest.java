package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.ParameterValue;
import com.serp.domain.parameter.ScopeContext;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.parameter.catalog.ScopeType;
import com.serp.repository.ParameterValueRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.web.dto.CreateParameterOverrideRequest;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** bkz. test.md FP-01 FAZ 2 - ParameterResolver öncelik merdiveni + ParameterOverrideService. */
@SpringBootTest
@Transactional
class ParameterResolverTest {

    private static final Long COMPANY = 1L;
    private static final String KEY = "INV_ALLOW_NEGATIVE_STOCK";

    @Autowired ParameterResolver resolver;
    @Autowired ParameterOverrideService overrideService;
    @Autowired ParameterValueRepository pvRepo;
    @Autowired SystemParameterRepository spRepo;

    private void setCompanyValue(String v) {
        SystemParameter sp = spRepo.findByCompanyIdAndParamKey(COMPANY, KEY).orElseThrow();
        sp.setParamValue(v);
        spRepo.saveAndFlush(sp);
    }

    private void addOverride(ScopeType type, Long scopeId, String value, LocalDate from, LocalDate to) {
        ParameterValue pv = new ParameterValue();
        pv.setCompanyId(COMPANY);
        pv.setParamKey(KEY);
        pv.setScopeType(type);
        pv.setScopeId(scopeId);
        pv.setParamValue(value);
        pv.setValidFrom(from);
        pv.setValidTo(to);
        pvRepo.saveAndFlush(pv);
    }

    @Test
    void fallsThrough_systemParam_thenCatalog_thenArg() {
        setCompanyValue("BLOCK");
        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.company(), LocalDate.now(), "ALLOW"))
                .isEqualTo("BLOCK");

        // system_parameters satırı yoksa katalog varsayılanı (WARN_AND_ALLOW)
        spRepo.findByCompanyIdAndParamKey(COMPANY, KEY).ifPresent(spRepo::delete);
        spRepo.flush();
        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.company(), LocalDate.now(), "ALLOW"))
                .isEqualTo("WARN_AND_ALLOW");
    }

    @Test
    void warehouseScopeOverridesCompany_whenEffective() {
        setCompanyValue("ALLOW");
        addOverride(ScopeType.WAREHOUSE, 42L, "BLOCK", LocalDate.now().minusDays(1), null);

        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.warehouse(42L), LocalDate.now(), "x"))
                .isEqualTo("BLOCK");
        // başka depo → şirket değeri
        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.warehouse(99L), LocalDate.now(), "x"))
                .isEqualTo("ALLOW");
        // kapsamsız (company) → şirket değeri
        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.company(), LocalDate.now(), "x"))
                .isEqualTo("ALLOW");
    }

    @Test
    void effectiveDateWindowRespected() {
        setCompanyValue("ALLOW");
        addOverride(ScopeType.WAREHOUSE, 7L, "BLOCK", LocalDate.now().plusDays(5), null);
        // bugün → henüz etkili değil
        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.warehouse(7L), LocalDate.now(), "x"))
                .isEqualTo("ALLOW");
        // 5 gün sonra → etkili
        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.warehouse(7L), LocalDate.now().plusDays(6), "x"))
                .isEqualTo("BLOCK");
    }

    @Test
    void companyScope_twoOpenVersions_latestValidFromWins_perDate() {
        // bkz. test.md FP-01 FAZ 3 - eski payroll_parameter_versions davranışı: iki açık uçlu
        // COMPANY dilimi (valid_to NULL), sorgu tarihine göre en güncel valid_from kazanır.
        setCompanyValue("ALLOW");
        addOverride(ScopeType.COMPANY, null, "BLOCK", LocalDate.of(2024, 1, 1), null);
        addOverride(ScopeType.COMPANY, null, "WARN_AND_ALLOW", LocalDate.of(2025, 1, 1), null);

        assertThat(resolver.resolveScopedOnly(COMPANY, KEY, ScopeContext.company(), LocalDate.of(2024, 6, 1)))
                .contains("BLOCK");
        assertThat(resolver.resolveScopedOnly(COMPANY, KEY, ScopeContext.company(), LocalDate.of(2025, 6, 1)))
                .contains("WARN_AND_ALLOW");
        // 2023 → hiçbir dilim etkili değil → boş (çağıran kendi fallback'ine düşer)
        assertThat(resolver.resolveScopedOnly(COMPANY, KEY, ScopeContext.company(), LocalDate.of(2023, 6, 1)))
                .isEmpty();
    }

    @Test
    void closedOverrideNotApplied() {
        setCompanyValue("ALLOW");
        addOverride(ScopeType.WAREHOUSE, 8L, "BLOCK", LocalDate.now().minusDays(10), LocalDate.now().minusDays(1));
        assertThat(resolver.resolveString(COMPANY, KEY, ScopeContext.warehouse(8L), LocalDate.now(), "x"))
                .isEqualTo("ALLOW");
    }

    @Test
    void overrideService_create_validatesScopeAndValue_andClosesPrevious() {
        var req = new CreateParameterOverrideRequest();
        req.setScopeType("WAREHOUSE");
        req.setScopeId(5L);
        req.setValue("BLOCK");
        var first = overrideService.create(COMPANY, 1L, KEY, req);
        assertThat(first.isOpen()).isTrue();

        // ikinci override aynı kapsam → ilki kapatılır
        var req2 = new CreateParameterOverrideRequest();
        req2.setScopeType("WAREHOUSE");
        req2.setScopeId(5L);
        req2.setValue("ALLOW");
        req2.setValidFrom(LocalDate.now().plusDays(1));
        overrideService.create(COMPANY, 1L, KEY, req2);

        var open = overrideService.listOpen(COMPANY, KEY);
        assertThat(open).hasSize(1);
        assertThat(open.get(0).getParamValue()).isEqualTo("ALLOW");
        assertThat(overrideService.history(COMPANY, KEY)).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void overrideService_rejectsScopeNotInCatalogLevels() {
        var req = new CreateParameterOverrideRequest();
        req.setScopeType("CUSTOMER"); // INV_ALLOW_NEGATIVE_STOCK yalnız COMPANY+WAREHOUSE
        req.setScopeId(1L);
        req.setValue("BLOCK");
        assertThatThrownBy(() -> overrideService.create(COMPANY, 1L, KEY, req))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kapsamında tanımlanamaz");
    }

    @Test
    void overrideService_rejectsInvalidEnumValue() {
        var req = new CreateParameterOverrideRequest();
        req.setScopeType("WAREHOUSE");
        req.setScopeId(1L);
        req.setValue("BANANA");
        assertThatThrownBy(() -> overrideService.create(COMPANY, 1L, KEY, req))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void overrideService_edit_optimisticLock() {
        var req = new CreateParameterOverrideRequest();
        req.setScopeType("WAREHOUSE");
        req.setScopeId(3L);
        req.setValue("BLOCK");
        var created = overrideService.create(COMPANY, 1L, KEY, req);

        assertThatThrownBy(() -> overrideService.edit(COMPANY, 1L, created.getId(), "ALLOW", null, null, 999L))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        var edited = overrideService.edit(COMPANY, 1L, created.getId(), "ALLOW", null, "değişti", created.getVersion());
        assertThat(edited.getParamValue()).isEqualTo("ALLOW");
    }
}
