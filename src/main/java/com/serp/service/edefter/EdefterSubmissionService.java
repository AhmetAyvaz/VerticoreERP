package com.serp.service.edefter;

import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterArtifact;
import com.serp.domain.edefter.EdefterBerat;
import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.EdefterSubmissionStatus;
import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.edefter.EdefterSubmission;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterSignatureRepository;
import com.serp.repository.edefter.EdefterSubmissionRepository;
import com.serp.service.AuditLogService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - spec §30-35. e-Defter berat gönderimi.
 *
 * <ul>
 *   <li><b>Idempotency (spec §31):</b> {@code idempotencyKey = SUB:{periodId}:sha256(sıralı berat
 *       hash'leri)}. Aktif/başarılı bir gönderim varsa YENİSİ yaratılmaz, mevcut döner.</li>
 *   <li><b>Yanıt validasyonu (spec §33):</b> yalnızca HTTP 200 değil - {@code accepted}/{@code
 *       rejected}/{@code errorCode} de değerlendirilir.</li>
 *   <li><b>Hata sınıfı (spec §32):</b> TRANSIENT → dönem SIGNED'a döner, iş FAILED (yeniden
 *       denenebilir); PERMANENT → GIB_REJECTED.</li>
 *   <li><b>Kesinti/zaman damgası (spec §35):</b> TRANSIENT'te TSA yapılandırılmışsa beratlara
 *       zaman damgası alınır (yasal süre kaçmaz).</li>
 * </ul>
 */
@Service
public class EdefterSubmissionService {

    private final EdefterPeriodRepository periodRepository;
    private final EdefterArtifactRepository artifactRepository;
    private final EdefterBeratRepository beratRepository;
    private final EdefterSignatureRepository signatureRepository;
    private final EdefterSubmissionRepository submissionRepository;
    private final EdefterArtifactStorage storage;
    private final EdefterCryptoService cryptoService;
    private final SubmissionProviderRegistry providerRegistry;
    private final EdefterTimestampService timestampService;
    private final EdefterStateTransitionService stateTransitionService;
    private final AuditLogService auditLogService;

    public EdefterSubmissionService(
            EdefterPeriodRepository periodRepository,
            EdefterArtifactRepository artifactRepository,
            EdefterBeratRepository beratRepository,
            EdefterSignatureRepository signatureRepository,
            EdefterSubmissionRepository submissionRepository,
            EdefterArtifactStorage storage,
            EdefterCryptoService cryptoService,
            SubmissionProviderRegistry providerRegistry,
            EdefterTimestampService timestampService,
            EdefterStateTransitionService stateTransitionService,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.artifactRepository = artifactRepository;
        this.beratRepository = beratRepository;
        this.signatureRepository = signatureRepository;
        this.submissionRepository = submissionRepository;
        this.storage = storage;
        this.cryptoService = cryptoService;
        this.providerRegistry = providerRegistry;
        this.timestampService = timestampService;
        this.stateTransitionService = stateTransitionService;
        this.auditLogService = auditLogService;
    }

    public enum Outcome { SUBMITTED, GIB_REJECTED, TRANSIENT_FAILURE, ALREADY_SUBMITTED }

    public record SubmissionResult(Outcome outcome, Long submissionId, String gibReference, String message) {}

    @Transactional
    public SubmissionResult submit(Long companyId, Long periodId, Long userId, String jobId, String correlationId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));
        if (period.getStatus() != EdefterState.SUBMITTING) {
            throw EdefterException.conflict("INVALID_STATE_FOR_SUBMISSION",
                    "Gönderim SUBMITTING durumunda çağrılmalı (mevcut: " + period.getStatus() + ").");
        }

        List<EdefterArtifact> beratArtifacts = artifactRepository
                .findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(periodId).stream()
                .filter(a -> a.getGenerationRunId() != null && a.getGenerationRunId().equals(period.getGenerationRunId()))
                .filter(a -> a.getArtifactType() == EdefterArtifactType.JOURNAL_BERAT
                        || a.getArtifactType() == EdefterArtifactType.GENERAL_LEDGER_BERAT)
                .toList();
        if (beratArtifacts.isEmpty()) {
            throw EdefterException.conflict("NO_BERAT_TO_SUBMIT", "Gönderilecek imzalı berat yok.");
        }

        // spec §31 - idempotency
        String hashConcat = beratArtifacts.stream().map(EdefterArtifact::getSha256Hash).sorted()
                .reduce("", (a, b) -> a + b);
        String baseKey = "SUB:" + periodId + ":" + cryptoService.sha256Hex(hashConcat);
        var existing = submissionRepository.findByIdempotencyKey(baseKey);
        if (existing.isPresent()) {
            EdefterSubmission ex = existing.get();
            if (List.of(EdefterSubmissionStatus.SUBMITTED, EdefterSubmissionStatus.GIB_PROCESSING,
                    EdefterSubmissionStatus.GIB_APPROVED).contains(ex.getStatus())) {
                // zaten gönderilmiş - dönemi SUBMITTED'a getir (SUBMITTING'de kalmasın) ve dön
                if (period.getStatus() == EdefterState.SUBMITTING) {
                    stateTransitionService.transition(period, EdefterState.SUBMITTED, userId,
                            "Zaten gönderilmiş (idempotent) - submission " + ex.getId(), jobId, correlationId);
                }
                return new SubmissionResult(Outcome.ALREADY_SUBMITTED, ex.getId(), ex.getGibReference(),
                        "Bu berat seti zaten gönderilmiş (idempotent).");
            }
        }
        String idemKey = existing.isPresent() ? baseKey + ":a" + System.nanoTime() : baseKey;

        var provider = providerRegistry.resolve(companyId);
        String environment = providerRegistry.environment(companyId);

        EdefterSubmission submission = new EdefterSubmission();
        submission.setCompanyId(companyId);
        submission.setPeriodId(periodId);
        submission.setProvider(provider.type());
        submission.setEnvironment(environment);
        submission.setIdempotencyKey(idemKey);
        submission.setRequestId(java.util.UUID.randomUUID().toString());
        submission.setCorrelationId(correlationId != null ? correlationId : java.util.UUID.randomUUID().toString());
        submission.setStatus(EdefterSubmissionStatus.SUBMITTING);
        submission.setSubmittedAt(LocalDateTime.now());
        submission = submissionRepository.save(submission);

        List<EdefterSubmissionProvider.BeratPayload> payloads = new ArrayList<>();
        for (EdefterArtifact ba : beratArtifacts) {
            String xml = new String(storage.readBytes(ba.getStorageKey()), java.nio.charset.StandardCharsets.UTF_8);
            String sigValue = signatureRepository.findByArtifactId(ba.getId()).stream()
                    .findFirst().map(s -> s.getSignatureValue()).orElse(null);
            payloads.add(new EdefterSubmissionProvider.BeratPayload(
                    ba.getId(), ba.getBookType() == null ? null : ba.getBookType().name(),
                    ba.getPartNumber(), xml, ba.getSha256Hash(), sigValue));
        }

        EdefterSubmissionProvider.SubmitResult res = provider.submit(
                new EdefterSubmissionProvider.SubmitRequest(companyId, periodId, environment, payloads));

        submission.setResponseCode(res.responseCode());
        submission.setResponseMessage(res.responseMessage());
        submission.setUpdatedAt(LocalDateTime.now());

        if (res.accepted()) {
            submission.setStatus(EdefterSubmissionStatus.SUBMITTED);
            submission.setGibReference(res.gibReference());
            submission.setGibSubmissionId(res.gibSubmissionId());
            submissionRepository.save(submission);
            final Long subId = submission.getId();
            beratArtifacts.forEach(ba -> markBerat(periodId, ba, EdefterBeratStatus.SUBMITTED, subId));
            period.setSubmissionId(submission.getId());
            periodRepository.save(period);
            stateTransitionService.transition(period, EdefterState.SUBMITTED, userId,
                    "GİB'e gönderildi (submission " + submission.getId() + ", ref " + res.gibReference() + ")",
                    jobId, correlationId);
            auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "EDEFTER_SUBMITTED",
                    "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " GİB'e gönderildi ("
                            + provider.type() + ", ref " + res.gibReference() + ")",
                    "EdefterPeriod", periodId, userId, "SUBMIT", null, null, correlationId, jobId);
            return new SubmissionResult(Outcome.SUBMITTED, submission.getId(), res.gibReference(), res.responseMessage());
        }

        if (res.rejected()) {
            submission.setStatus(EdefterSubmissionStatus.GIB_REJECTED);
            submission.setLastErrorCode(res.errorCode());
            submission.setLastErrorMessage(res.errorMessage());
            submission.setLastErrorClass(res.errorClass());
            submissionRepository.save(submission);
            period.setSubmissionId(submission.getId());
            periodRepository.save(period);
            stateTransitionService.transition(period, EdefterState.GIB_REJECTED, userId,
                    "GİB reddetti: [" + res.errorCode() + "] " + res.errorMessage(), jobId, correlationId);
            auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "EDEFTER_GIB_REJECTED",
                    "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " GİB reddi: "
                            + res.errorCode(), "EdefterPeriod", periodId, userId, "GIB_REJECT", null, null, correlationId, jobId);
            return new SubmissionResult(Outcome.GIB_REJECTED, submission.getId(), null,
                    "[" + res.errorCode() + "] " + res.errorMessage());
        }

        // TRANSIENT (spec §32) - dönemi SIGNED'a geri al, iş yeniden denenebilir.
        submission.setStatus(EdefterSubmissionStatus.FAILED);
        submission.setRetryCount(submission.getRetryCount() + 1);
        submission.setLastErrorCode(res.errorCode());
        submission.setLastErrorMessage(res.errorMessage());
        submission.setLastErrorClass(res.errorClass());
        submissionRepository.save(submission);

        // spec §35 - GİB erişilemiyor: yasal süre için zaman damgası al.
        int stamped = 0;
        if (timestampService.isConfigured(companyId)) {
            stamped = timestampService.acquireForPeriod(companyId, periodId,
                    beratArtifacts.stream().map(EdefterArtifact::getId).toList());
        }

        period.setSubmissionId(submission.getId());
        periodRepository.save(period);
        stateTransitionService.transition(period, EdefterState.SIGNED, userId,
                "Gönderim geçici hata (" + res.errorCode() + ") - yeniden denenecek"
                        + (stamped > 0 ? "; " + stamped + " berata zaman damgası alındı" : ""),
                jobId, correlationId);
        auditLogService.edefter(AuditSeverity.WARNING, companyId, "EDEFTER_SUBMISSION_TRANSIENT",
                "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " gönderimi geçici hata: "
                        + res.errorCode() + (stamped > 0 ? " (zaman damgası: " + stamped + ")" : ""),
                "EdefterPeriod", periodId, userId, "SUBMIT_TRANSIENT", null, null, correlationId, jobId);
        return new SubmissionResult(Outcome.TRANSIENT_FAILURE, submission.getId(), null,
                "Geçici hata: [" + res.errorCode() + "] " + res.errorMessage());
    }

    private void markBerat(Long periodId, EdefterArtifact beratArt, EdefterBeratStatus status, Long submissionId) {
        beratRepository.findByPeriodId(periodId).stream()
                .filter(b -> b.getBookType() == beratArt.getBookType() && b.getPartNumber().equals(beratArt.getPartNumber()))
                .findFirst()
                .ifPresent(b -> {
                    b.setStatus(status);
                    b.setGibSubmissionId(submissionId);
                    beratRepository.save(b);
                });
    }

    public boolean isProviderNotConfigured(Long companyId) {
        return providerRegistry.resolve(companyId).type() == SubmissionProviderType.NOT_CONFIGURED;
    }
}
