package com.serp.service;

import com.serp.domain.parameter.ScopeContext;
import com.serp.domain.parameter.catalog.LegalRates;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.web.dto.CreateParameterOverrideRequest;
import com.serp.web.dto.LegalRateDto;
import com.serp.web.dto.ParameterOverrideDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

/** Yasal oran/eşiklerin tarihli değerleri (bkz. {@link LegalRates}); tüketiciler {@link #decimal} ile belge tarihindeki değeri okur. */
@Service
public class LegalRateService {

    private final ParameterResolver parameterResolver;
    private final ParameterOverrideService overrideService;

    public LegalRateService(ParameterResolver parameterResolver, ParameterOverrideService overrideService) {
        this.parameterResolver = parameterResolver;
        this.overrideService = overrideService;
    }

    /** {@code atDate} (null = bugün) tarihinde geçerli değer; tarihli kayıt yoksa katalog varsayılanı. */
    public BigDecimal decimal(Long companyId, String key, LocalDate atDate) {
        return parameterResolver.resolveBigDecimal(companyId, key, ScopeContext.company(),
                atDate == null ? LocalDate.now() : atDate, BigDecimal.ZERO);
    }

    public int integer(Long companyId, String key, LocalDate atDate) {
        return decimal(companyId, key, atDate).intValue();
    }

    public List<LegalRateDto> list(Long companyId) {
        LocalDate today = LocalDate.now();
        return LegalRates.KEYS.stream().map(key -> {
            var def = ParameterCatalog.byKey(key).orElseThrow();
            return new LegalRateDto(key, def.displayTitle(), def.description(), def.unitLabel(),
                    parameterResolver.resolveString(companyId, key, ScopeContext.company(), today, def.defaultValue()),
                    overrideService.history(companyId, key));
        }).toList();
    }

    public ParameterOverrideDto add(Long companyId, Long userId, String key, String value, LocalDate validFrom, String note) {
        if (!LegalRates.is(key)) {
            throw new IllegalArgumentException("Bu anahtar yasal oran değildir: " + key);
        }
        var req = new CreateParameterOverrideRequest();
        req.setScopeType("COMPANY");
        req.setValue(value);
        req.setValidFrom(validFrom);
        req.setNote(note);
        return overrideService.create(companyId, userId, key, req);
    }
}
