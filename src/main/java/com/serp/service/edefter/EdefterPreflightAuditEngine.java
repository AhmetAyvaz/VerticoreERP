package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.PrecheckSeverity;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.edefter.EdefterPrecheckResult;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterPrecheckResultRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - spec §10-12. Ön-uçuş denetim motoru. Üç validasyon grubunu
 * ({@link EdefterAccountingValidator}, {@link EdefterDocumentValidator}, {@link
 * EdefterTechnicalValidator}) çalıştırır, bulguları {@code edefter_precheck_results}'a
 * ({@code runId} ile) yazar, özet döndürür. HİÇBİR muhasebe kaydını DEĞİŞTİRMEZ.
 */
@Service
public class EdefterPreflightAuditEngine {

    private final EdefterAccountingValidator accountingValidator;
    private final EdefterDocumentValidator documentValidator;
    private final EdefterTechnicalValidator technicalValidator;
    private final EdefterPrecheckResultRepository resultRepository;
    private final EdefterPeriodRepository periodRepository;

    public EdefterPreflightAuditEngine(
            EdefterAccountingValidator accountingValidator,
            EdefterDocumentValidator documentValidator,
            EdefterTechnicalValidator technicalValidator,
            EdefterPrecheckResultRepository resultRepository,
            EdefterPeriodRepository periodRepository) {
        this.accountingValidator = accountingValidator;
        this.documentValidator = documentValidator;
        this.technicalValidator = technicalValidator;
        this.resultRepository = resultRepository;
        this.periodRepository = periodRepository;
    }

    public record PrecheckSummary(long runId, boolean passed, int errors, int warnings, int infos, int total) {}

    /**
     * @param runId benzersiz çalıştırma kimliği (job.id kullanılır); {@code edefter_precheck_results}
     *     satırları bununla gruplanır.
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.CompanyRepository companyRepository;

    /** GİB XBRL-GL zorunlu mükellef/mali müşavir bilgileri (Şirket Profili > e-Defter Bilgileri) eksikse uyarı; üretim aşaması ayrıca durdurur. */
    private List<EdefterPrecheckFinding> entityProfileFindings(Long companyId) {
        try {
            EdefterXmlGenerator.requireEntityProfile(companyRepository.findById(companyId).orElse(null));
            return List.of();
        } catch (EdefterException e) {
            return List.of(EdefterPrecheckFinding.warning(com.serp.domain.edefter.EdefterEnums.PrecheckGroup.TECHNICAL,
                    "ENTITY_PROFILE_INCOMPLETE", "Company", companyId, e.getMessage()));
        }
    }

    @Transactional
    public PrecheckSummary run(Long companyId, Long periodId, long runId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));

        List<EdefterPrecheckFinding> findings = new ArrayList<>();
        findings.addAll(accountingValidator.validate(period));
        findings.addAll(documentValidator.validate(period));
        findings.addAll(technicalValidator.validate(period));
        findings.addAll(entityProfileFindings(companyId));

        List<EdefterPrecheckResult> rows = new ArrayList<>();
        for (EdefterPrecheckFinding fnd : findings) {
            EdefterPrecheckResult r = new EdefterPrecheckResult();
            r.setCompanyId(companyId);
            r.setPeriodId(periodId);
            r.setRunId(runId);
            r.setCheckGroup(fnd.group());
            r.setCode(fnd.code());
            r.setSeverity(fnd.severity());
            r.setEntityType(fnd.entityType());
            r.setEntityId(fnd.entityId());
            r.setMessage(fnd.message());
            rows.add(r);
        }
        resultRepository.saveAll(rows);

        int errors = (int) findings.stream().filter(x -> x.severity() == PrecheckSeverity.ERROR).count();
        int warnings = (int) findings.stream().filter(x -> x.severity() == PrecheckSeverity.WARNING).count();
        int infos = (int) findings.stream().filter(x -> x.severity() == PrecheckSeverity.INFO).count();

        period.setPrecheckRunId(runId);
        periodRepository.save(period);

        return new PrecheckSummary(runId, errors == 0, errors, warnings, infos, findings.size());
    }
}
