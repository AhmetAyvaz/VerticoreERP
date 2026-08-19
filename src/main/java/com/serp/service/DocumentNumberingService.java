package com.serp.service;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Belge numarasi uretici. `system_parameters`'taki `*_NUMBERING_FORMAT` /
 * `*_AUTO_CODE_FORMAT` parametreleri tanimliysa bunlari token'lar
 * ({@code {YYYY}}, {@code {YY}}, {@code {MM}}, {@code {DD}}, {@code {SEQ}},
 * {@code {SEQ:N}}) uygulayarak isler; tanimli degilse basit
 * {@code PREFIX-YIL-000001} formatina duser (bkz. SS1.14, SS2.9, SS5.6).
 */
@Service
public class DocumentNumberingService {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\{(YYYY|YY|MM|DD|SEQ(?::(\\d+))?)\\}");

    private final SystemParameterService systemParameterService;

    public DocumentNumberingService(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    /** Format parametresi tanimli degilse kullanilan basit varsayilan sema. */
    public String next(String prefix, int year, long sequence) {
        return "%s-%d-%06d".formatted(prefix, year, sequence);
    }

    /** companyId+formatParamKey'den okunan formati uygular; parametre yoksa fallbackPrefix ile next(...) davranisina duser. */
    public String generate(Long companyId, String formatParamKey, String fallbackPrefix, long sequence) {
        String format = systemParameterService.getString(companyId, formatParamKey, null);
        LocalDate today = LocalDate.now();
        if (format == null || format.isBlank()) {
            return next(fallbackPrefix, today.getYear(), sequence);
        }
        return render(format, today, sequence);
    }

    private String render(String format, LocalDate date, long sequence) {
        Matcher matcher = TOKEN_PATTERN.matcher(format);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String token = matcher.group(1);
            String replacement;
            if (token.startsWith("SEQ")) {
                int width = matcher.group(2) != null ? Integer.parseInt(matcher.group(2)) : 6;
                replacement = String.format("%0" + width + "d", sequence);
            } else {
                replacement = switch (token) {
                    case "YYYY" -> String.valueOf(date.getYear());
                    case "YY" -> String.format("%02d", date.getYear() % 100);
                    case "MM" -> String.format("%02d", date.getMonthValue());
                    case "DD" -> String.format("%02d", date.getDayOfMonth());
                    default -> matcher.group();
                };
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
