package com.serp.web.dto;

import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. test.md FP-01 - {@code GET /api/settings/parameter-catalog} çıktısı: katalog metadata'sı
 * + bu şirket için kaydedilmiş güncel değer (varsa).
 */
@Getter
@Setter
@NoArgsConstructor
public class ParameterCatalogEntryDto {
    private String paramKey;
    private String module;
    private String dataType;
    /** Katalog varsayılanı. Secret parametrelerde {@code null}. */
    private String defaultValue;
    private String enumOptions;
    private String unitLabel;
    private String displayTitle;
    private String description;
    /** Bu parametreyi okuyan sınıf(lar). Boş = "bağlanmamış". */
    private List<String> consumedBy;
    private String min;
    private String max;
    private String regex;
    private List<String> scopeLevels;
    private boolean advanced;
    private boolean secret;
    private List<String> dependsOn;
    private List<String> conflictsWith;
    /** bkz. test.md FP-01 FAZ 3 - değer-duyarlı tutarlılık kuralları (UI grey-out / uyarı). */
    private List<RuleDto> rules;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class RuleDto {
        /** {@code REQUIRES} | {@code CONFLICTS} */
        private String kind;
        /** Bu parametre bu değere ayarlanınca kural tetiklenir ({@code null} = her değer). */
        private String whenValue;
        private String otherKey;
        private String otherValue;
        private String message;
    }

    /** Bu şirket için {@code system_parameters}'ta kaydedilmiş değer (yoksa {@code null} = katalog varsayılanı geçerli). Secret ise maske. */
    private String currentCompanyValue;
    /** {@code consumedBy} boş değil (bir kod okuyor). */
    private boolean bound;
    /** Katalogda tanımlı (her zaman {@code true} bu uç noktada). */
    private boolean known;
}
