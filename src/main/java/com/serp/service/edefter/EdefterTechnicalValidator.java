package com.serp.service.edefter;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.edefter.EdefterEnums.PrecheckGroup;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.JournalEntryRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - spec §10 (TECHNICAL VALIDATION). Teknik sınırlar
 * (max dosya boyutu / kayıt sayısı) {@link EdefterTechnicalRuleProvider} üzerinden
 * {@code edefter_rule_versions}'tan okunur - KODDA HARD-CODE EDİLMEZ (spec §36). Sınır
 * aşımı burada ERROR değil, WARNING/INFO olarak raporlanır (asıl bölme kararı FAZ 6
 * generation'da parametrik kurala göre verilir).
 */
@Component
public class EdefterTechnicalValidator {

    /** Kaba satır-başı XML bayt tahmini (gerçek boyut FAZ 6 generation'da ölçülür). */
    private static final long APPROX_BYTES_PER_LINE = 900L;

    private final JournalEntryRepository journalEntryRepository;
    private final EdefterTechnicalRuleProvider ruleProvider;

    public EdefterTechnicalValidator(JournalEntryRepository journalEntryRepository,
            EdefterTechnicalRuleProvider ruleProvider) {
        this.journalEntryRepository = journalEntryRepository;
        this.ruleProvider = ruleProvider;
    }

    public List<EdefterPrecheckFinding> validate(EdefterPeriod period) {
        Long companyId = period.getCompanyId();
        LocalDate asOf = period.getEndDate();
        List<JournalEntry> entries = journalEntryRepository.findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(
                companyId, period.getStartDate(), period.getEndDate()).stream()
                .filter(e -> e.getStatus() == JournalStatus.POSTED && !Boolean.TRUE.equals(e.getIsDeleted()))
                .toList();
        long lineCount = entries.stream().mapToLong(e -> e.getLines().size()).sum();

        List<EdefterPrecheckFinding> f = new java.util.ArrayList<>();
        var G = PrecheckGroup.TECHNICAL;

        // Kural sürümleri çözülebiliyor mu? (spec §19 - reproducibility için gerekli)
        for (String code : List.of("MAX_FILE_SIZE_BYTES", "SUBMITTABLE_ARTIFACTS", "XSD_VERSION", "DEADLINE_FORMULA")) {
            if (ruleProvider.resolve(companyId, code, asOf).isEmpty()) {
                f.add(EdefterPrecheckFinding.error(G, "TEC-001", "EdefterRuleVersion", null,
                        "Teknik kural sürümü çözülemedi: " + code + " (edefter_rule_versions'a geçerli bir sürüm ekleyin)."));
            }
        }

        long maxRecordCount = ruleProvider.longValue(companyId, "MAX_RECORD_COUNT", asOf, 0);
        if (maxRecordCount > 0 && lineCount > maxRecordCount) {
            f.add(EdefterPrecheckFinding.warning(G, "TEC-002", "EdefterPeriod", period.getId(),
                    "Dönemdeki satır sayısı (" + lineCount + ") teknik kayıt sınırını (" + maxRecordCount
                            + ") aşıyor - XML birden fazla parçaya (part) bölünecek."));
        }

        long maxFileSize = ruleProvider.longValue(companyId, "MAX_FILE_SIZE_BYTES", asOf, 0);
        long approxSize = lineCount * APPROX_BYTES_PER_LINE;
        if (maxFileSize > 0 && approxSize > maxFileSize) {
            f.add(EdefterPrecheckFinding.warning(G, "TEC-003", "EdefterPeriod", period.getId(),
                    "Tahmini XML boyutu (~" + (approxSize / 1024 / 1024) + " MB) teknik boyut sınırını aşıyor - "
                            + "XML parçalara bölünecek (kesin karar FAZ 6 generation'da ölçülen boyuta göre verilir)."));
        }

        f.add(EdefterPrecheckFinding.info(G, "TEC-000", "EdefterPeriod", period.getId(),
                entries.size() + " fiş / " + lineCount + " satır; tahmini boyut ~"
                        + Math.max(1, approxSize / 1024) + " KB."));
        return f;
    }
}
