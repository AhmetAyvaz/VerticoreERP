package com.serp.service.edefter;

import com.fasterxml.jackson.databind.JsonNode;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 127 - spec §65-66. Berat yükleme son tarihi hesabı.
 *
 * <p><b>KRİTİK (spec §1.1):</b> gerçek GİB deadline formülü (mükellef tipi + vergi dönemi +
 * yükleme tercihine göre) BURADA HARD-CODE EDİLMEZ. Formül {@code edefter_rule_versions}'daki
 * {@code DEADLINE_FORMULA} kuralından ({@link EdefterTechnicalRuleProvider}) okunur. Şu an seed
 * edilen formül bir İSKELETTİR ({@code source_reference = PENDING_VERIFICATION}) - gerçek
 * mevzuat değeri doğrulandığında yeni bir kural sürümü eklenir, kod değişmez.
 *
 * <p>Desteklenen formül türleri:
 * <ul>
 *   <li>{@code MONTH_PLUS_N}: dönem ayının sonundan {@code monthsAfter} ay sonrası; {@code
 *       dayOfMonth} = "LAST" ya da sabit gün.</li>
 * </ul>
 */
@Service
public class EdefterDeadlineRuleProvider {

    private final EdefterTechnicalRuleProvider ruleProvider;

    public EdefterDeadlineRuleProvider(EdefterTechnicalRuleProvider ruleProvider) {
        this.ruleProvider = ruleProvider;
    }

    public record DeadlineResult(LocalDate deadline, String ruleVersion) {}

    /**
     * @param taxpayerType mükellef tipi (CORPORATE / INDIVIDUAL ...) - formül bunu kullanabilir
     * @param preference   yükleme tercihi (aylık / vergi dönemi bazlı)
     * @param periodEnd    e-Defter döneminin son günü (ör. 30.06.2026)
     */
    public DeadlineResult compute(Long companyId, String taxpayerType, UploadPreference preference, LocalDate periodEnd) {
        JsonNode formula = ruleProvider.value(companyId, "DEADLINE_FORMULA", periodEnd);
        String version = ruleProvider.versionLabel(companyId, "DEADLINE_FORMULA", periodEnd);
        String type = formula.path("type").asText("MONTH_PLUS_N");

        LocalDate deadline;
        if ("MONTH_PLUS_N".equals(type)) {
            int monthsAfter = formula.path("monthsAfter").asInt(3);
            // TAX_PERIOD_BASED tercihinde (KDV dönemine bağlı yükleme) bazı mükelleflerde ek
            // süre olabilir - iskelet: tercihe göre +0/+1 ay ayarı formülden okunur.
            monthsAfter += preference == UploadPreference.TAX_PERIOD_BASED
                    ? formula.path("taxPeriodExtraMonths").asInt(0) : 0;
            LocalDate base = periodEnd.plusMonths(monthsAfter);
            String dom = formula.path("dayOfMonth").asText("LAST");
            deadline = "LAST".equalsIgnoreCase(dom)
                    ? base.withDayOfMonth(base.lengthOfMonth())
                    : base.withDayOfMonth(Math.min(Integer.parseInt(dom), base.lengthOfMonth()));
        } else {
            throw EdefterException.conflict("DEADLINE_FORMULA_UNSUPPORTED",
                    "Desteklenmeyen deadline formül türü: " + type);
        }
        return new DeadlineResult(deadline, version);
    }
}
