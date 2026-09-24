package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Duzenleme yalnizca
 * "kurallari" degistirir - Ekran/Alan Adi/Kapsam/Tip (kimlik alanlari)
 * olusturma aninda sabitlenir, CustomerForm/SettingsParameterForm'daki
 * "en azindan Değer" oncekiyle ayni desen.
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateFieldDefinitionRequest {
    private String description;
    private String dropdownOptions;
    private Boolean isActive;
    private Boolean isRequired;
    private BigDecimal minValue;
    private BigDecimal maxValue;
    private Integer exactLength;
    private String formatPattern;
    private Boolean showInReport;
}
