package com.serp.service.edefter;

import com.fasterxml.jackson.databind.JsonNode;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.repository.PublicHolidayRepository;
import com.serp.domain.hr.PublicHoliday;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 127 - spec §65-66. Berat yükleme son tarihi hesabı.
 *
 * <p>Formülün sayıları (kaç ay sonra, hangi gün) {@code edefter_rule_versions}'daki
 * {@code DEADLINE_FORMULA} kuralından ({@link EdefterTechnicalRuleProvider}) okunur; yalnızca
 * hesaplama mantığı burada. Desteklenen tür {@code TR_EDEFTER_BERAT}:
 * <ul>
 *   <li>Aylık yükleme: dönem ayı + {@code monthlyMonthsAfter}; geçici vergi bazlı: çeyrek sonu +
 *       {@code quarterlyMonthsAfter}.</li>
 *   <li>Hesap dönemi son ayı (veya son çeyrek) için {@code yearEndMonthsAfter} (beyanname ayını
 *       izleyen ay).</li>
 *   <li>Gün: {@code dayByTaxpayer} (kurumlar 14, gelir vergisi 10). Hafta sonu / resmi tatile
 *       denk gelirse izleyen ilk iş günü.</li>
 * </ul>
 * Tatil kaynağı şirketin {@code public_holidays} tablosudur; girilmemiş tatiller hesaba katılmaz.
 */
@Service
public class EdefterDeadlineRuleProvider {

    private final EdefterTechnicalRuleProvider ruleProvider;
    private final PublicHolidayRepository holidayRepository;

    public EdefterDeadlineRuleProvider(EdefterTechnicalRuleProvider ruleProvider,
            PublicHolidayRepository holidayRepository) {
        this.ruleProvider = ruleProvider;
        this.holidayRepository = holidayRepository;
    }

    public record DeadlineResult(LocalDate deadline, String ruleVersion) {}

    /**
     * @param taxpayerType  CORPORATE / INDIVIDUAL
     * @param preference    yükleme tercihi (aylık / geçici vergi dönemi bazlı)
     * @param periodEnd     e-Defter döneminin son günü (ör. 30.06.2026)
     * @param fiscalYearEnd mali yılın son günü (son ay kuralı için)
     */
    public DeadlineResult compute(Long companyId, String taxpayerType, UploadPreference preference,
            LocalDate periodEnd, LocalDate fiscalYearEnd) {
        JsonNode formula = ruleProvider.value(companyId, "DEADLINE_FORMULA", periodEnd);
        String version = ruleProvider.versionLabel(companyId, "DEADLINE_FORMULA", periodEnd);
        String type = formula.path("type").asText();
        if (!"TR_EDEFTER_BERAT".equals(type)) {
            throw EdefterException.conflict("DEADLINE_FORMULA_UNSUPPORTED",
                    "Desteklenmeyen deadline formül türü: " + type);
        }
        String tp = "INDIVIDUAL".equals(taxpayerType) ? "INDIVIDUAL" : "CORPORATE";

        // Geçici vergi bazlı yüklemede dönem, içinde bulunduğu çeyreğin sonuna sayılır.
        boolean quarterly = preference == UploadPreference.TAX_PERIOD_BASED;
        int toQuarterEnd = quarterly ? Math.floorMod(fiscalYearEnd.getMonthValue() - periodEnd.getMonthValue(), 3) : 0;
        LocalDate anchor = periodEnd.plusMonths(toQuarterEnd);
        int monthsAfter = anchor.getMonth() == fiscalYearEnd.getMonth()
                ? formula.path("yearEndMonthsAfter").path(tp).asInt()
                : formula.path(quarterly ? "quarterlyMonthsAfter" : "monthlyMonthsAfter").asInt();

        LocalDate base = anchor.plusMonths(monthsAfter);
        int day = formula.path("dayByTaxpayer").path(tp).asInt();
        LocalDate deadline = applyOverride(formula, periodEnd, base.withDayOfMonth(Math.min(day, base.lengthOfMonth())));
        return new DeadlineResult(nextBusinessDay(companyId, deadline), version);
    }

    /** Sirküler/tebliğle tek seferlik uzatma: formülde {@code "overrides":[{"fromPeriodEnd":"2026-01-31","toPeriodEnd":"2026-03-31","deadline":"2026-09-30"}]}
     * varsa dönem sonu bu aralıktaki dönemlerin son tarihi verilen tarih olur (yeni kural versiyonuyla eklenir). */
    public static LocalDate applyOverride(JsonNode formula, LocalDate periodEnd, LocalDate computed) {
        for (JsonNode o : formula.path("overrides")) {
            LocalDate from = LocalDate.parse(o.path("fromPeriodEnd").asText());
            LocalDate to = LocalDate.parse(o.path("toPeriodEnd").asText());
            if (!periodEnd.isBefore(from) && !periodEnd.isAfter(to)) {
                return LocalDate.parse(o.path("deadline").asText());
            }
        }
        return computed;
    }

    private LocalDate nextBusinessDay(Long companyId, LocalDate date) {
        Set<LocalDate> holidays = holidayRepository
                .findByCompanyIdAndHolidayDateBetween(companyId, date, date.plusDays(15)).stream()
                .map(PublicHoliday::getHolidayDate).collect(Collectors.toSet());
        while (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY
                || holidays.contains(date)) {
            date = date.plusDays(1);
        }
        return date;
    }
}
