package com.serp.web.dto;

import com.serp.domain.parameter.FieldDefinition;

/** bkz. FieldDefinitionController (Kurulum CRUD) ve FieldConfigController (dinamik form okuma) - ikisi de ayni DTO seklini paylasir. */
public final class FieldDefinitionMapper {

    private FieldDefinitionMapper() {}

    public static FieldDefinitionDto toDto(FieldDefinition f) {
        FieldDefinitionDto dto = new FieldDefinitionDto();
        dto.setId(f.getId());
        dto.setScreenKey(f.getScreenKey());
        dto.setScreenLabel(f.getScreenLabel());
        dto.setFieldKey(f.getFieldKey());
        dto.setFieldLabel(f.getFieldLabel());
        dto.setDescription(f.getDescription());
        dto.setFieldScope(f.getFieldScope() == null ? null : f.getFieldScope().name());
        dto.setFieldType(f.getFieldType() == null ? null : f.getFieldType().name());
        dto.setDropdownOptions(f.getDropdownOptions());
        dto.setIsActive(f.getIsActive());
        dto.setIsRequired(f.getIsRequired());
        dto.setIsLocked(f.getIsLocked());
        dto.setConditionalOnFieldKey(f.getConditionalOnFieldKey());
        dto.setConditionalLengthRequired(f.getConditionalLengthRequired());
        dto.setMinValue(f.getMinValue());
        dto.setMaxValue(f.getMaxValue());
        dto.setExactLength(f.getExactLength());
        dto.setFormatPattern(f.getFormatPattern());
        dto.setShowInReport(f.getShowInReport());
        dto.setDisplayOrder(f.getDisplayOrder());
        return dto;
    }
}
