package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class FieldDefinitionDto {
    private Long id;
    private String screenKey;
    private String screenLabel;
    private String fieldKey;
    private String fieldLabel;
    private String fieldScope;
    private String fieldType;
    private String dropdownOptions;
    private Boolean isActive;
    private Boolean isRequired;
    private BigDecimal minValue;
    private BigDecimal maxValue;
    private Integer exactLength;
    private String formatPattern;
    private Boolean showInReport;
    private Integer displayOrder;
}
