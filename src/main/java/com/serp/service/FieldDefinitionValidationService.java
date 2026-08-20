package com.serp.service;

import com.serp.domain.parameter.FieldDefinition;
import com.serp.repository.FieldDefinitionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - Kurulum ekranindaki "Alan
 * Ayarlari"nda tanimlanan kurallari (zorunluluk, min/max, tam uzunluk,
 * format) gercek Create/Update isteklerinde dogrulayan jenerik servis.
 * UI'da alani gizlemek tek basina yeterli degildir (API dogrudan
 * cagrilabilir) - bu yuzden ayni kurallar burada tekrar zorlanir.
 *
 * Cagiran controller/service, entity'ye ozgu DTO alanlarini field_key'e
 * eslemekten sorumludur (orn. "risk_limiti" -> dto.getRiskLimit()) - bu
 * servis yalnizca field_definitions kurallarini bu Map uzerinde uygular.
 *
 * Not (partial update): bu projedeki PUT uc noktalari sparse JSON PATCH
 * degil, DTO'nun tamamini yeniden gonderen "full replace" semantigi
 * kullanir (bkz. CustomerController vb.) - bu yuzden "alan DTO'da
 * gonderilmemis" ile "alan null gonderilmis" JSON seviyesinde ayirt
 * edilemez. validateUpdate bu nedenle yalnizca `values` Map'inde KEY'i
 * bulunan alanlari kontrol eder (cagiran, o an formda gosterilmeyen/
 * degismeyen alanlari Map'e hic koymayarak partial-update niyetini
 * ifade edebilir); anahtari varsa degeri null/bos olsa da zorunluluk
 * kontrolu calisir.
 */
@Service
public class FieldDefinitionValidationService {

    private final FieldDefinitionRepository fieldDefinitionRepository;

    public FieldDefinitionValidationService(FieldDefinitionRepository fieldDefinitionRepository) {
        this.fieldDefinitionRepository = fieldDefinitionRepository;
    }

    public void validateCreate(Long companyId, String screenKey, Map<String, Object> values) {
        for (FieldDefinition f : activeFields(companyId, screenKey)) {
            validateField(f, values, true);
        }
    }

    public void validateUpdate(Long companyId, String screenKey, Map<String, Object> values) {
        for (FieldDefinition f : activeFields(companyId, screenKey)) {
            if (!values.containsKey(f.getFieldKey())) {
                continue;
            }
            validateField(f, values, true);
        }
    }

    private List<FieldDefinition> activeFields(Long companyId, String screenKey) {
        return fieldDefinitionRepository
                .findByCompanyIdAndScreenKeyAndIsDeletedFalseOrderByDisplayOrderAsc(companyId, screenKey)
                .stream()
                .filter(f -> Boolean.TRUE.equals(f.getIsActive()))
                .toList();
    }

    private void validateField(FieldDefinition f, Map<String, Object> values, boolean checkRequired) {
        Object rawValue = values.get(f.getFieldKey());
        boolean empty = rawValue == null || (rawValue instanceof String s && s.isBlank());

        if (checkRequired && Boolean.TRUE.equals(f.getIsRequired()) && empty) {
            throw new IllegalArgumentException(f.getFieldLabel() + " alani zorunludur");
        }
        if (empty) {
            return;
        }

        switch (f.getFieldType()) {
            case NUMBER -> validateNumber(f, rawValue);
            case TEXT -> validateText(f, rawValue);
            case DATE -> validateFormatPattern(f, rawValue);
            case DROPDOWN -> validateDropdown(f, rawValue);
        }
    }

    private void validateNumber(FieldDefinition f, Object rawValue) {
        BigDecimal value;
        try {
            value = new BigDecimal(rawValue.toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(f.getFieldLabel() + " sayisal bir deger olmalidir");
        }
        if (f.getMinValue() != null && value.compareTo(f.getMinValue()) < 0) {
            throw new IllegalArgumentException(f.getFieldLabel() + " en az " + f.getMinValue() + " olmalidir");
        }
        if (f.getMaxValue() != null && value.compareTo(f.getMaxValue()) > 0) {
            throw new IllegalArgumentException(f.getFieldLabel() + " en fazla " + f.getMaxValue() + " olabilir");
        }
    }

    private void validateText(FieldDefinition f, Object rawValue) {
        String value = rawValue.toString();
        if (f.getExactLength() != null && value.length() != f.getExactLength()) {
            throw new IllegalArgumentException(f.getFieldLabel() + " tam olarak " + f.getExactLength() + " karakter olmalidir");
        }
        validateFormatPattern(f, rawValue);
    }

    private void validateFormatPattern(FieldDefinition f, Object rawValue) {
        String pattern = f.getFormatPattern();
        if (pattern == null || pattern.isBlank()) {
            return;
        }
        try {
            if (!Pattern.matches(pattern, rawValue.toString())) {
                throw new IllegalArgumentException(f.getFieldLabel() + " beklenen formata uymuyor: " + pattern);
            }
        } catch (java.util.regex.PatternSyntaxException e) {
            // format_pattern regex degil (orn. "dd.MM.yyyy" gibi bir tarih deseni ifadesi) - dogrulama atlanir.
        }
    }

    private void validateDropdown(FieldDefinition f, Object rawValue) {
        if (f.getDropdownOptions() == null || f.getDropdownOptions().isBlank()) {
            return;
        }
        List<String> options = List.of(f.getDropdownOptions().split(","));
        String value = rawValue.toString();
        if (options.stream().map(String::trim).noneMatch(o -> o.equals(value))) {
            throw new IllegalArgumentException(f.getFieldLabel() + " gecerli bir secenek olmalidir: " + f.getDropdownOptions());
        }
    }
}
