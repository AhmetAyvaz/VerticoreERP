package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
import static com.serp.domain.parameter.ParameterDataType.STRING;

import com.serp.domain.parameter.ParameterDataType;
import java.util.List;
import java.util.Optional;

/**
 * bkz. test.md FP-01 FAZ 3 - runtime'da string birleştirmeyle üretilen parametre key'leri
 * ({@code "POS_ACCT_" + method}, {@code "HR_DISABILITY_DEDUCTION_" + degree} vb.). Bu key'ler
 * tek tek katalogda listelenemez; ait oldukları AİLE bir şablon tanımlar. {@link ParameterCatalog#byKey}
 * tam eşleşme bulamazsa aileden bir {@link ParameterDefinition} sentezler.
 */
public final class ParameterFamily {

    private ParameterFamily() {}

    /** @param prefix key öneki (ör. "POS_ACCT_"). @param suffix zorunlu sonek ("" = yok). */
    public record FamilyDefinition(
            String prefix,
            String suffix,
            ParameterModule module,
            ParameterDataType dataType,
            String defaultValue,
            String unitLabel,
            String titleTemplate,
            String description,
            String regex,
            String min,
            String max,
            List<String> consumedBy) {

        boolean matches(String key) {
            return key.startsWith(prefix) && key.endsWith(suffix) && key.length() > prefix.length() + suffix.length();
        }

        ParameterDefinition synthesize(String key) {
            String token = key.substring(prefix.length(), key.length() - suffix.length());
            return new ParameterDefinition(
                    key, module, dataType, defaultValue, null, unitLabel,
                    titleTemplate.replace("{}", token), description, consumedBy, min, max, regex,
                    List.of(ScopeType.COMPANY), false, false, List.of(), List.of(), List.of());
        }
    }

    public static final List<FamilyDefinition> ALL = List.of(
        new FamilyDefinition("POS_ACCT_", "", ParameterModule.SALES, STRING, "108.01", null,
                "POS {} Tahsilat Hesabı",
                "POS ödeme yöntemi ({}) için tahsilatın işleneceği TDHP hesabı.",
                CatalogRegex.ACCOUNT_CODE, null, null,
                List.of("service.PosReceiptService (dinamik: \"POS_ACCT_\" + yontem)")),

        new FamilyDefinition("HR_DISABILITY_DEDUCTION_", "", ParameterModule.HR, DECIMAL, "0", "TL",
                "Engellilik İndirimi (Derece {})",
                "GVK 31: engellilik derecesine ({}) göre aylık gelir vergisi matrahından indirim tutarı.",
                null, "0", null,
                List.of("service.PayrollService (dinamik: \"HR_DISABILITY_DEDUCTION_\" + derece)")),

        new FamilyDefinition("HR_SGK_INCENTIVE_", "_RATE", ParameterModule.HR, DECIMAL, "5", "%",
                "SGK Teşviki Oranı ({})",
                "SGK teşvik kanunu ({}) için işveren SGK prim indirim oranı %.",
                null, "0", "100",
                List.of("service.PayrollService (dinamik: \"HR_SGK_INCENTIVE_\" + kod + \"_RATE\")")));

    public static Optional<ParameterDefinition> synthesize(String key) {
        return ALL.stream().filter(f -> f.matches(key)).findFirst().map(f -> f.synthesize(key));
    }

    public static boolean isFamilyKey(String key) {
        return ALL.stream().anyMatch(f -> f.matches(key));
    }
}
