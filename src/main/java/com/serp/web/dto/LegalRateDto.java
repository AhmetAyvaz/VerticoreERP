package com.serp.web.dto;

import java.util.List;

/** "Yasal Oranlar ve Eşikler" satırı: bugün geçerli değer + tarihli değer geçmişi. */
public record LegalRateDto(
        String paramKey, String title, String description, String unit, String currentValue,
        List<ParameterOverrideDto> history) {}
