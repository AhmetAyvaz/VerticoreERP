package com.serp.domain.parameter.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.parameter.ParameterValueValidator;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * bkz. test.md FP-01 - kod tanımlı {@link ParameterCatalog} ile veritabanındaki
 * {@code system_parameters} seed'lerinin sürüklenmesini (drift) yakalar.
 */
@SpringBootTest
class ParameterCatalogConsistencyTest {

    private static final Long TEMPLATE_COMPANY = 1L;

    /** Katalogda OLMAYAN ama DB'de bulunan, bilinçli olarak legacy bırakılan key'ler. */
    private static final Set<String> LEGACY_WHITELIST = Set.of();

    @Autowired SystemParameterRepository repo;

    private Map<String, SystemParameter> dbRows() {
        return repo.findByCompanyId(TEMPLATE_COMPANY).stream()
                .collect(Collectors.toMap(SystemParameter::getParamKey, Function.identity(), (a, b) -> a));
    }

    @Test
    void everySeededKeyIsInCatalog() {
        Set<String> missing = new TreeSet<>();
        for (String key : dbRows().keySet()) {
            if (!ParameterCatalog.isKnown(key) && !LEGACY_WHITELIST.contains(key)) {
                missing.add(key);
            }
        }
        assertThat(missing).as("katalogda eksik parametreler").isEmpty();
    }

    @Test
    void everyCatalogKeyHasASeededRow() {
        Set<String> missing = new TreeSet<>();
        Map<String, SystemParameter> db = dbRows();
        for (ParameterDefinition def : ParameterCatalog.ALL) {
            // yasal oranlar system_parameters'ta değil, tarihli parameter_value'da tutulur (LegalRates)
            if (!db.containsKey(def.key()) && !LegalRates.is(def.key())) {
                missing.add(def.key());
            }
        }
        assertThat(missing).as("DB'de seed satırı olmayan katalog key'leri").isEmpty();
    }

    @Test
    void dataTypeAndEnumOptionsMatchSeed() {
        Map<String, SystemParameter> db = dbRows();
        List<String> mismatches = new java.util.ArrayList<>();
        for (ParameterDefinition def : ParameterCatalog.ALL) {
            SystemParameter row = db.get(def.key());
            if (row == null) {
                continue;
            }
            if (row.getDataType() != def.dataType()) {
                mismatches.add(def.key() + ": dataType katalog=" + def.dataType() + " db=" + row.getDataType());
            }
            String dbEnum = row.getEnumOptions() == null ? "" : row.getEnumOptions().trim();
            String catEnum = def.enumOptions() == null ? "" : def.enumOptions().trim();
            if (!normalizeCsv(dbEnum).equals(normalizeCsv(catEnum))) {
                mismatches.add(def.key() + ": enumOptions katalog=[" + catEnum + "] db=[" + dbEnum + "]");
            }
        }
        assertThat(mismatches).isEmpty();
    }

    @Test
    void catalogDefaultEqualsSeededValue() {
        Map<String, SystemParameter> db = dbRows();
        List<String> mismatches = new java.util.ArrayList<>();
        for (ParameterDefinition def : ParameterCatalog.ALL) {
            SystemParameter row = db.get(def.key());
            String catVal = def.defaultValue() == null ? "" : def.defaultValue().trim();
            if (row == null || def.secret() || catVal.isEmpty()) {
                // secret + boş-varsayılan (ortama özgü: SMTP/SMS/URL) key'leri drift kontrolünden muaf
                continue;
            }
            String dbVal = row.getParamValue() == null ? "" : row.getParamValue().trim();
            if (!dbVal.equals(catVal)) {
                mismatches.add(def.key() + ": default katalog='" + catVal + "' db='" + dbVal + "'");
            }
        }
        assertThat(mismatches)
                .as("katalog varsayılanı seed ile uyuşmuyor - biri manuel düzeltilmeli")
                .isEmpty();
    }

    @Test
    void catalogDefaultPassesOwnValidator() {
        for (ParameterDefinition def : ParameterCatalog.ALL) {
            if (def.defaultValue() == null || def.defaultValue().isEmpty()) {
                continue;
            }
            ParameterValueValidator.validateAndNormalize(def, def.defaultValue());
        }
    }

    @Test
    void secretFlagMatchesIsSecretKeyHeuristic() {
        List<String> mismatches = new java.util.ArrayList<>();
        for (ParameterDefinition def : ParameterCatalog.ALL) {
            boolean heuristic = com.serp.service.SystemParameterService.isSecretKey(def.key());
            if (heuristic != def.secret()) {
                mismatches.add(def.key() + ": secret katalog=" + def.secret() + " heuristik=" + heuristic);
            }
        }
        assertThat(mismatches).isEmpty();
    }

    @Test
    void dependsOnAndConflictsWithReferenceExistingKeys() {
        List<String> bad = new java.util.ArrayList<>();
        for (ParameterDefinition def : ParameterCatalog.ALL) {
            def.dependsOn().forEach(k -> { if (!ParameterCatalog.isKnown(k)) bad.add(def.key() + " dependsOn " + k); });
            def.conflictsWith().forEach(k -> { if (!ParameterCatalog.isKnown(k)) bad.add(def.key() + " conflictsWith " + k); });
        }
        assertThat(bad).isEmpty();
    }

    @Test
    void ruleTargetsReferenceExistingKeys() {
        List<String> bad = new java.util.ArrayList<>();
        for (ParameterDefinition def : ParameterCatalog.ALL) {
            for (var rule : def.rules()) {
                if (!ParameterCatalog.isKnown(rule.otherKey())) {
                    bad.add(def.key() + " -> " + rule.otherKey());
                }
            }
        }
        assertThat(bad).as("ParameterRule.otherKey katalogda yok").isEmpty();
    }

    @Test
    void everyFamilyKeyExampleSynthesizesConsistently() {
        // aile örnekleri: sentezlenen tanım kendi validator'ından geçmeli
        // bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" (PROGRESS madde 230) - POS_ACCT_
        // ailesi kaldırıldı (artık hiçbir kod tarafından okunmuyor, bkz. ParameterFamily.java).
        List<String> samples = List.of("HR_DISABILITY_DEDUCTION_1", "HR_SGK_INCENTIVE_5510_RATE");
        for (String key : samples) {
            ParameterDefinition def = ParameterCatalog.byKey(key).orElseThrow(
                    () -> new AssertionError("aile sentezi başarısız: " + key));
            assertThat(def.bound()).as(key + " aile tüketicisi").isTrue();
            if (def.defaultValue() != null && !def.defaultValue().isEmpty()) {
                ParameterValueValidator.validateAndNormalize(def, def.defaultValue());
            }
        }
    }

    @Test
    void everySeededModuleIsInModuleEnum() {
        Set<String> bad = new TreeSet<>();
        for (SystemParameter row : repo.findByCompanyId(TEMPLATE_COMPANY)) {
            try {
                ParameterModule.valueOf(row.getModule());
            } catch (IllegalArgumentException e) {
                bad.add(row.getParamKey() + " -> " + row.getModule());
            }
        }
        assertThat(bad).as("ParameterModule enum'da olmayan module değerleri").isEmpty();
    }

    private static String normalizeCsv(String csv) {
        if (csv.isEmpty()) {
            return "";
        }
        return java.util.Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .collect(Collectors.joining(","));
    }
}
