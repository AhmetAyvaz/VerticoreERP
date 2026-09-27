package com.serp.service;

import com.serp.domain.inventory.Category;
import com.serp.domain.parameter.Numerator;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.CategoryRepository;
import com.serp.repository.NumeratorRepository;
import com.serp.web.dto.NumeratorDto;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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
                        "Bu işlem için numaratör tanımlanmamış (" + objectType + ") - once Sistem > Numaratör Yönetimi'nden tanımlayın."));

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
            throw new IllegalArgumentException("EAN-13 check digit hesaplamak için tam 12 haneli rakam gerekir: " + twelveDigits);
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = twelveDigits.charAt(i) - '0';
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        return (10 - (sum % 10)) % 10;
    }

    // ── CRUD (bkz. NumeratorController) - platform panelinden (companyId açık parametre) VE şirket
    // tarafından (CurrentUser.companyId()) AYNI mantıkla çağrılır; tekrar yazılmaz (bkz. ponytail). ──

    @Transactional(readOnly = true)
    public List<NumeratorDto> list(Long companyId) {
        return numeratorRepository.findByCompanyIdOrderByObjectTypeAsc(companyId).stream().map(NumeratorService::toDto).toList();
    }

    @Transactional
    public NumeratorDto create(Long companyId, NumeratorDto req) {
        NumeratorObjectType objectType = parseObjectType(req.getObjectType());
        numeratorRepository.findByCompanyIdAndObjectType(companyId, objectType).ifPresent(n -> {
            throw new BusinessRuleViolationException("Bu nesne türü için zaten bir numaratör tanımlı: " + objectType);
        });
        Numerator numerator = new Numerator();
        numerator.setCompanyId(companyId);
        numerator.setObjectType(objectType);
        applyAndValidate(numerator, req);
        numerator.setCreatedAt(LocalDateTime.now());
        numerator.setUpdatedAt(LocalDateTime.now());
        return toDto(numeratorRepository.save(numerator));
    }

    @Transactional
    public NumeratorDto update(Long companyId, Long id, NumeratorDto req) {
        Numerator numerator = numeratorRepository.findById(id)
                .filter(n -> companyId.equals(n.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Numaratör bulunamadı: id=" + id));
        applyAndValidate(numerator, req);
        numerator.setUpdatedAt(LocalDateTime.now());
        return toDto(numeratorRepository.save(numerator));
    }

    /**
     * bkz. GÖREV bölüm 1.A.7 (Kritik Kısıt) - EAN-13 açıkken Ayraç zorlanarak boşa çekilir
     * (frontend zaten devre dışı bırakır, burası API doğrudan çağrılsa bile aynı kuralı
     * uygular) ve önek+dolgu TOPLAMININ tam 12 haneli rakam olması ZORUNLU kılınır (13.
     * hane check digit olarak üretim anında eklenir - burada saklanmaz).
     */
    private void applyAndValidate(Numerator numerator, NumeratorDto req) {
        if (req.getLabel() == null || req.getLabel().isBlank()) {
            throw new IllegalArgumentException("Etiket zorunludur");
        }
        int padding = req.getPadding() == null ? 6 : req.getPadding();
        if (padding < 1 || padding > 15) {
            throw new IllegalArgumentException("Sayaç hane sayısı 1-15 arasında olmalıdır");
        }
        boolean ean13 = Boolean.TRUE.equals(req.getIsEan13());
        String prefix = req.getPrefix() == null ? "" : req.getPrefix().trim();
        String separator = ean13 ? "" : (req.getSeparator() == null ? "" : req.getSeparator());

        if (ean13) {
            if (prefix.contains("{")) {
                throw new IllegalArgumentException(
                        "EAN-13 numaratöründe dinamik token ({CATEGORY_CODE} vb.) kullanılamaz - önek sabit rakamlardan oluşmalıdır.");
            }
            if (!prefix.matches("\\d*")) {
                throw new IllegalArgumentException("EAN-13 numaratöründe önek yalnızca rakam içerebilir.");
            }
            if (prefix.length() + padding != 12) {
                throw new IllegalArgumentException(
                        "EAN-13 için önek uzunluğu + dolgu hanesi TAM 12 olmalıdır (13. hane check digit olarak otomatik eklenir). "
                                + "Şu an: " + prefix.length() + " + " + padding + " = " + (prefix.length() + padding));
            }
        }

        numerator.setLabel(req.getLabel().trim());
        numerator.setPrefix(prefix);
        numerator.setSeparator(separator);
        numerator.setPadding(padding);
        numerator.setYearlyReset(Boolean.TRUE.equals(req.getYearlyReset()));
        numerator.setIsEan13(ean13);
    }

    private NumeratorObjectType parseObjectType(String value) {
        try {
            return NumeratorObjectType.valueOf(value);
        } catch (Exception e) {
            throw new IllegalArgumentException("Geçersiz Modul/Nesne turu: " + value);
        }
    }

    private static NumeratorDto toDto(Numerator n) {
        NumeratorDto dto = new NumeratorDto();
        dto.setId(n.getId());
        dto.setObjectType(n.getObjectType().name());
        dto.setLabel(n.getLabel());
        dto.setPrefix(n.getPrefix());
        dto.setSeparator(n.getSeparator());
        dto.setPadding(n.getPadding());
        dto.setCurrentCounter(n.getCurrentCounter());
        dto.setYearlyReset(n.getYearlyReset());
        dto.setIsEan13(n.getIsEan13());
        return dto;
    }
}
