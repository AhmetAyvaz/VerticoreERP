package com.serp.domain.parameter;

import com.serp.domain.parameter.catalog.ParameterDefinition;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

/**
 * bkz. test.md FP-02 / SEC-04 - {@code SystemParameterController}'in {@code create}/{@code update}
 * uc noktalari HICBIR sunucu-tarafli dogrulama yapmiyordu: enum-disi deger (orn.
 * {@code INV_ALLOW_NEGATIVE_STOCK = "BANANA"}) ya da sayisal olmayan DECIMAL degeri
 * ({@code ACCT_CASH_TEVSIK_LIMIT = "not-a-number"}) HTTP 200 ile saklaniyor, ardindan
 * {@code SystemParameterService.getBoolean/getInteger/getBigDecimal} tuketicisi ya sessizce
 * koddaki varsayilana dusuyor ya da {@code NumberFormatException} ile 500 firlatiyordu.
 *
 * <p>Bu yardimci, tip + enum secenekleri ile deger tutarliligini kontrol eder ve degeri
 * normalize eder (bas/son bosluk kirpma). Gecersiz deger {@link IllegalArgumentException}
 * firlatir (GlobalExceptionHandler -> 400).
 */
public final class ParameterValueValidator {

    private ParameterValueValidator() {}

    /**
     * @param dataType    parametrenin tipi (zorunlu)
     * @param enumOptions  ENUM tipi icin virgulle ayrilmis gecerli degerler (bos olabilir)
     * @param rawValue     kullanicidan gelen ham deger (null olabilir)
     * @return saklanmaya hazir, normalize edilmis (kirpilmis) deger
     * @throws IllegalArgumentException deger tip/enum ile tutarsizsa
     */
    public static String validateAndNormalize(ParameterDataType dataType, String enumOptions, String rawValue) {
        String value = rawValue == null ? "" : rawValue.trim();
        ParameterDataType type = dataType == null ? ParameterDataType.STRING : dataType;

        switch (type) {
            case BOOLEAN -> {
                if (value.isEmpty()) {
                    throw new IllegalArgumentException("Bu parametre 'true' veya 'false' olmalıdır.");
                }
                if (value.equalsIgnoreCase("true")) {
                    return "true";
                }
                if (value.equalsIgnoreCase("false")) {
                    return "false";
                }
                throw new IllegalArgumentException(
                        "Geçersiz BOOLEAN değeri: '" + value + "'. Yalnızca 'true' veya 'false' kabul edilir.");
            }
            case INTEGER -> {
                if (value.isEmpty()) {
                    return "";
                }
                try {
                    return new BigInteger(value).toString();
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Geçersiz TAM SAYI değeri: '" + value + "'.");
                }
            }
            case DECIMAL -> {
                if (value.isEmpty()) {
                    return "";
                }
                try {
                    return new BigDecimal(value).toPlainString();
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Geçersiz ONDALIK değeri: '" + value + "'.");
                }
            }
            case ENUM -> {
                Set<String> allowed = parseOptions(enumOptions);
                if (allowed.isEmpty()) {
                    // enum_options tanimlanmamis - bu bir konfigurasyon eksigi; degeri serbest metin
                    // gibi kabul et ama bos birakma.
                    if (value.isEmpty()) {
                        throw new IllegalArgumentException("ENUM parametresi için bir değer seçilmelidir.");
                    }
                    return value;
                }
                if (!allowed.contains(value)) {
                    throw new IllegalArgumentException(
                            "Geçersiz seçim: '" + value + "'. Izin verilen değerler: "
                                    + String.join(", ", allowed));
                }
                return value;
            }
            default -> {
                return value;
            }
        }
    }

    /**
     * bkz. test.md FP-01 - katalog girişine göre doğrular: tip + enum + {@code min}/{@code max}
     * (INTEGER/DECIMAL, BigDecimal karşılaştırması) + {@code regex} (STRING).
     */
    public static String validateAndNormalize(ParameterDefinition def, String rawValue) {
        String normalized = validateAndNormalize(def.dataType(), def.enumOptions(), rawValue);

        boolean numeric = def.dataType() == ParameterDataType.INTEGER || def.dataType() == ParameterDataType.DECIMAL;
        if (numeric && !normalized.isEmpty()) {
            BigDecimal v = new BigDecimal(normalized);
            if (def.min() != null && v.compareTo(new BigDecimal(def.min())) < 0) {
                throw new IllegalArgumentException("Değer en az " + def.min() + " olmalıdır (girilen: " + normalized + ").");
            }
            if (def.max() != null && v.compareTo(new BigDecimal(def.max())) > 0) {
                throw new IllegalArgumentException("Değer en fazla " + def.max() + " olmalıdır (girilen: " + normalized + ").");
            }
        }

        if (def.dataType() == ParameterDataType.STRING && def.regex() != null && !normalized.isEmpty()) {
            try {
                if (!Pattern.matches(def.regex(), normalized)) {
                    throw new IllegalArgumentException(
                            "'" + normalized + "' bu parametre için geçerli bir biçimde değil.");
                }
            } catch (PatternSyntaxException e) {
                // katalogdaki regex bozuksa değeri reddetme - guard test bunu yakalar
            }
        }
        return normalized;
    }

    private static Set<String> parseOptions(String enumOptions) {
        if (enumOptions == null || enumOptions.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(enumOptions.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
