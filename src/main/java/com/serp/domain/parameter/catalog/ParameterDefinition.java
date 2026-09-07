package com.serp.domain.parameter.catalog;

import com.serp.domain.parameter.ParameterDataType;
import java.util.List;

/**
 * bkz. test.md FP-01 / §14 - kod tarafından tanımlı bir parametrenin tam tanımı. Katalog
 * ({@link ParameterCatalog}) bu kayıtların değişmez bir listesidir; kullanıcı yalnız katalogdaki
 * bir key'e değer atayabilir (serbest key yaratılamaz).
 *
 * <ul>
 *   <li>{@code consumedBy} - bu parametreyi OKUYAN sınıf(lar), {@code "paket.Sınıf"} biçiminde.
 *       Boş liste = "bağlanmamış" (hiçbir kod okumuyor) → UI'da rozet, geliştirici için TODO.</li>
 *   <li>{@code min}/{@code max} - INTEGER/DECIMAL için sınır (string, {@code BigDecimal} ile
 *       karşılaştırılır). {@code regex} - STRING için Java {@code Pattern}.</li>
 *   <li>{@code scopeLevels} - bu parametrenin HANGİ kapsamlarda tanımlanabileceği. FAZ 1'de
 *       hepsi {@code [COMPANY]}; bir key'in tüketicisi scope-aware çözümlemeye taşındığında
 *       genişletilir (UI scope seçiciyi bu listeye göre kilitler).</li>
 *   <li>{@code advanced} - varsayılan gizli (Kontrol Paneli "Gelişmiş ayarları göster").</li>
 *   <li>{@code secret} - değer maskeленir; {@code SystemParameterController.isSecretKey} ile tutarlı olmalı.</li>
 * </ul>
 */
public record ParameterDefinition(
        String key,
        ParameterModule module,
        ParameterDataType dataType,
        String defaultValue,
        String enumOptions,
        String unitLabel,
        String displayTitle,
        String description,
        List<String> consumedBy,
        String min,
        String max,
        String regex,
        List<ScopeType> scopeLevels,
        boolean advanced,
        boolean secret,
        List<String> dependsOn,
        List<String> conflictsWith,
        List<ParameterRule> rules) {

    public ParameterDefinition {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Parametre key boş olamaz");
        }
        if (module == null || dataType == null) {
            throw new IllegalArgumentException(key + ": module ve dataType zorunlu");
        }
        consumedBy = consumedBy == null ? List.of() : List.copyOf(consumedBy);
        scopeLevels = (scopeLevels == null || scopeLevels.isEmpty())
                ? List.of(ScopeType.COMPANY)
                : List.copyOf(scopeLevels);
        dependsOn = dependsOn == null ? List.of() : List.copyOf(dependsOn);
        conflictsWith = conflictsWith == null ? List.of() : List.copyOf(conflictsWith);
        rules = rules == null ? List.of() : List.copyOf(rules);
        if (dataType == ParameterDataType.ENUM && (enumOptions == null || enumOptions.isBlank())) {
            throw new IllegalArgumentException(key + ": ENUM tipi için enumOptions zorunlu");
        }
    }

    public boolean bound() {
        return !consumedBy.isEmpty();
    }

    // ---- akıcı kurucu (katalog dosyalarını kısa tutmak için) ----

    public static Builder of(String key, ParameterModule module, ParameterDataType dataType, String defaultValue) {
        return new Builder(key, module, dataType, defaultValue);
    }

    public static final class Builder {
        private final String key;
        private final ParameterModule module;
        private final ParameterDataType dataType;
        private final String defaultValue;
        private String enumOptions;
        private String unitLabel;
        private String displayTitle;
        private String description;
        private List<String> consumedBy = List.of();
        private String min;
        private String max;
        private String regex;
        private List<ScopeType> scopeLevels = List.of(ScopeType.COMPANY);
        private boolean advanced;
        private boolean secret;
        private List<String> dependsOn = List.of();
        private List<String> conflictsWith = List.of();
        private final java.util.ArrayList<ParameterRule> rules = new java.util.ArrayList<>();

        private Builder(String key, ParameterModule module, ParameterDataType dataType, String defaultValue) {
            this.key = key;
            this.module = module;
            this.dataType = dataType;
            this.defaultValue = defaultValue;
        }

        public Builder title(String t) { this.displayTitle = t; return this; }
        public Builder desc(String d) { this.description = d; return this; }
        public Builder enumOpts(String e) { this.enumOptions = e; return this; }
        public Builder unit(String u) { this.unitLabel = u; return this; }
        public Builder consumedBy(String... c) { this.consumedBy = List.of(c); return this; }
        public Builder min(String m) { this.min = m; return this; }
        public Builder max(String m) { this.max = m; return this; }
        public Builder range(String lo, String hi) { this.min = lo; this.max = hi; return this; }
        public Builder regex(String r) { this.regex = r; return this; }
        public Builder scopes(ScopeType... s) { this.scopeLevels = List.of(s); return this; }
        public Builder advanced() { this.advanced = true; return this; }
        public Builder secret() { this.secret = true; return this; }
        public Builder dependsOn(String... d) { this.dependsOn = List.of(d); return this; }
        public Builder conflictsWith(String... c) { this.conflictsWith = List.of(c); return this; }

        /** bu parametre {@code whenValue}'ya ayarlanınca {@code otherKey == otherValue} olmalı. */
        public Builder requires(String whenValue, String otherKey, String otherValue, String message) {
            rules.add(new ParameterRule(ParameterRule.Kind.REQUIRES, whenValue, otherKey, otherValue, message));
            return this;
        }

        /** bu parametre {@code whenValue}'ya ayarlanınca {@code otherKey != otherValue} olmalı. */
        public Builder conflicts(String whenValue, String otherKey, String otherValue, String message) {
            rules.add(new ParameterRule(ParameterRule.Kind.CONFLICTS, whenValue, otherKey, otherValue, message));
            return this;
        }

        public ParameterDefinition build() {
            return new ParameterDefinition(key, module, dataType, defaultValue, enumOptions, unitLabel,
                    displayTitle, description, consumedBy, min, max, regex, scopeLevels, advanced, secret,
                    dependsOn, conflictsWith, List.copyOf(rules));
        }
    }
}
