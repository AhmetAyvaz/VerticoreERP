package com.serp.service;

import com.serp.domain.inventory.Category;
import com.serp.domain.parameter.Numerator;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.CategoryRepository;
import com.serp.repository.NumeratorRepository;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. GÖREV bölüm 1-3 (madde 45) - Numaratör Yönetimi'nin gerçek üretim
 * motoru. `DocumentNumberingService`nin YERİNE GEÇMEZ (bkz. NumeratorObjectType
 * sınıf yorumu - Fatura/İrsaliye/Yevmiye vb. hâlâ eski sistemi kullanıyor);
 * bu servis yalnızca Stok Kodu ve Barkod için YENİ, atomik/kısım-bazlı
 * (prefix+separator+padding+dinamik token) üretimi sağlar.
 */
@Service
public class NumeratorService {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\{(CATEGORY_CODE|YYYY|YY)\\}");

    private final NumeratorRepository numeratorRepository;
    private final CategoryRepository categoryRepository;

    public NumeratorService(NumeratorRepository numeratorRepository, CategoryRepository categoryRepository) {
        this.numeratorRepository = numeratorRepository;
        this.categoryRepository = categoryRepository;
    }

    /**
     * bkz. GÖREV bölüm 3.2 - atomik sayaç artırımı `NumeratorRepository.incrementAndGet` ile
     * TEK native UPDATE'te yapılır; bu metod o değeri prefix/separator/padding (ve varsa
     * EAN-13 check digit) ile birleştirip NİHAİ kodu döner.
     */
    /**
     * bkz. PROGRESS madde 138 - {@link #generate} bir {@link IllegalStateException} fırlattığında
     * (numaratör tanımsız) çevreleyen {@code @Transactional} "rollback-only" işaretlenir; çağıran
     * onu yutup fallback'e düşse bile commit {@code UnexpectedRollbackException} ile patlar. Bu
     * yüzden {@link DocumentNumberGenerator} önce buradan var-mı diye sorar (fırlatmadan).
     */
    @Transactional(readOnly = true)
    public boolean isDefined(Long companyId, NumeratorObjectType objectType) {
        return numeratorRepository.findByCompanyIdAndObjectType(companyId, objectType).isPresent();
    }

    @Transactional
    public String generate(Long companyId, NumeratorObjectType objectType, Long categoryId) {
        Numerator numerator = numeratorRepository
                .findByCompanyIdAndObjectType(companyId, objectType)
                .orElseThrow(() -> new IllegalStateException(
                        "Bu islem icin numaratör tanımlanmamış (" + objectType + ") - once Sistem > Numaratör Yönetimi'nden tanımlayın."));

        String resolvedPrefix = resolvePrefix(numerator.getPrefix(), companyId, categoryId);
        boolean ean13 = Boolean.TRUE.equals(numerator.getIsEan13());

        if (ean13 && !resolvedPrefix.matches("\\d*")) {
            throw new BusinessRuleViolationException(
                    "EAN-13 numaratöründe önek yalnızca rakam içerebilir (kategori kodu sayısal olmalı): " + resolvedPrefix);
        }

        int year = LocalDate.now().getYear();
        long next = numeratorRepository.incrementAndGet(numerator.getId(), year);

        String separator = ean13 ? "" : (numerator.getSeparator() == null ? "" : numerator.getSeparator());
        int padding = numerator.getPadding() == null ? 6 : numerator.getPadding();
        String counterPart = String.format("%0" + padding + "d", next);
        String body = resolvedPrefix + separator + counterPart;

        if (!ean13) {
            return body;
        }

        if (body.length() != 12 || !body.matches("\\d{12}")) {
            throw new BusinessRuleViolationException(
                    "EAN-13 numaratör yapılandırması geçersiz: önek+dolgu tam 12 haneli rakam olmalı (şu an "
                            + body.length() + " karakter: '" + body + "'). Kurulum'dan öneki/dolguyu düzeltin.");
        }
        return body + eanCheckDigit(body);
    }

    /** {CATEGORY_CODE}/{YYYY}/{YY} tokenlarini gercek degerlerle degistirir; sabit metin oldugu gibi kalir. */
    private String resolvePrefix(String template, Long companyId, Long categoryId) {
        if (template == null || template.isBlank()) {
            return "";
        }
        LocalDate today = LocalDate.now();
        Matcher matcher = TOKEN_PATTERN.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String token = matcher.group(1);
            String replacement = switch (token) {
                case "CATEGORY_CODE" -> resolveCategoryCode(companyId, categoryId);
                case "YYYY" -> String.valueOf(today.getYear());
                case "YY" -> String.format("%02d", today.getYear() % 100);
                default -> matcher.group();
            };
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private String resolveCategoryCode(Long companyId, Long categoryId) {
        if (categoryId == null) {
            return "";
        }
        return categoryRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(categoryId, companyId)
                .map(Category::getCode)
                .filter(c -> c != null && !c.isBlank())
                .orElse("");
    }

    /**
     * bkz. GÖREV bölüm 1.A.7/4.3 - standart EAN-13/GTIN-13 Modulo-10 check digit algoritması:
     * soldan sağa 1. hane ağırlık 1, 2. hane ağırlık 3 (alternatif), toplamın 10'a tamamlayanı.
     * Örn: "400638133393" -> check digit 1 ("4006381333931" gerçek/bilinen bir EAN-13 örneğidir).
     */
    public static int eanCheckDigit(String twelveDigits) {
        if (twelveDigits == null || !twelveDigits.matches("\\d{12}")) {
            throw new IllegalArgumentException("EAN-13 check digit hesaplamak icin tam 12 haneli rakam gerekir: " + twelveDigits);
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = twelveDigits.charAt(i) - '0';
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        return (10 - (sum % 10)) % 10;
    }
}
