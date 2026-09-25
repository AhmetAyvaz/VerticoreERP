package com.serp.service.edefter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterJobStatus;
import com.serp.domain.edefter.EdefterJob;
import com.serp.repository.edefter.EdefterJobRepository;
import com.serp.service.AuditLogService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * bkz. PROGRESS madde 127 FAZ 2 - spec §47-49, §72. e-Defter ağır işlemlerinin kuyruğu + durum
 * kaydı. HTTP isteği içinde çalışmaz: {@link #enqueue} 202 + job_id döndürür, iş {@link
 * EdefterJobExecutor} (@Async) tarafından yürütülür, kullanıcı {@link #get} ile poll eder.
 *
 * <p><b>Eşzamanlılık (spec §49):</b> aynı (period, operation) için AYNI ANDA yalnızca bir aktif
 * (QUEUED/RUNNING) job olabilir - ikinci enqueue mevcut aktif job'u DÖNER (yeni yaratmaz),
 * hata fırlatmaz (idempotent). Terminal bir job varsa yeni çalıştırma yeni bir job üretir.
 *
 * <p>Durum güncelleme metotları ({@link #markRunning}/{@link #markFinished}) PUBLIC +
 * {@code REQUIRES_NEW}: {@link EdefterJobExecutor} (ayrı bean) üzerinden çağrıldığında proxy
 * devrede olur, runner çökse bile FAILED durumu kalıcı kalır.
 */
@Service
public class EdefterJobService {

    private static final Logger log = LoggerFactory.getLogger(EdefterJobService.class);
    private static final List<EdefterJobStatus> ACTIVE = List.of(EdefterJobStatus.QUEUED, EdefterJobStatus.RUNNING);

    private final EdefterJobRepository jobRepository;
    private final EdefterCryptoService cryptoService;
    private final AuditLogService auditLogService;
    private final EdefterJobExecutor executor;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public EdefterJobService(
            EdefterJobRepository jobRepository,
            EdefterCryptoService cryptoService,
            AuditLogService auditLogService,
            EdefterJobExecutor executor) {
        this.jobRepository = jobRepository;
        this.cryptoService = cryptoService;
        this.auditLogService = auditLogService;
        this.executor = executor;
    }

    // ── enqueue / query ──────────────────────────────────────────────────────

    @Transactional
    public EdefterJob enqueue(Long companyId, Long userId, EdefterJobOperation operation,
            Long periodId, Map<String, Object> params) {
        List<EdefterJob> active = jobRepository.findByPeriodIdAndOperationAndStatusIn(periodId, operation, ACTIVE);
        if (!active.isEmpty()) {
            return active.get(0); // spec §49 - idempotent
        }

        String base = operation.name() + ":" + periodId + ":" + cryptoService.sha256Hex(canonicalJson(params));
        String key = jobRepository.findByIdempotencyKey(base).isPresent() ? base + ":r" + System.nanoTime() : base;

        EdefterJob job = new EdefterJob();
        job.setJobId(UUID.randomUUID().toString());
        job.setCompanyId(companyId);
        job.setPeriodId(periodId);
        job.setOperation(operation);
        job.setStatus(EdefterJobStatus.QUEUED);
        job.setIdempotencyKey(key);
        job.setCorrelationId(UUID.randomUUID().toString());
        job.setCreatedBy(userId);
        job.setCreatedAt(LocalDateTime.now());
        job.setParamsJson(writeJson(params));
        EdefterJob saved = jobRepository.save(job);

        auditLogService.edefter(AuditSeverity.INFO, companyId, "EDEFTER_JOB_ENQUEUED",
                operation + " kuyruğa alındı (dönem " + periodId + ")", "EdefterJob", saved.getId(),
                userId, "ENQUEUE", null, null, saved.getCorrelationId(), saved.getJobId());

        // enqueue COMMIT olduktan SONRA async tetikle (aksi halde executor henüz görünmeyen
        // bir satırı okur). Aktif transaction yoksa doğrudan.
        final String jobId = saved.getJobId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executor.launch(jobId);
                }
            });
        } else {
            executor.launch(jobId);
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public EdefterJob get(String jobId, Long companyId) {
        return jobRepository.findByJobIdAndCompanyId(jobId, companyId)
                .orElseThrow(() -> EdefterException.notFound("JOB_NOT_FOUND", "İş bulunamadı: " + jobId));
    }

    @Transactional(readOnly = true)
    public List<EdefterJob> listForPeriod(Long companyId, Long periodId) {
        return jobRepository.findByCompanyIdAndPeriodIdOrderByIdDesc(companyId, periodId);
    }

    @Transactional
    public EdefterJob cancel(String jobId, Long companyId, Long userId) {
        EdefterJob job = get(jobId, companyId);
        if (job.getStatus() != EdefterJobStatus.QUEUED) {
            throw EdefterException.conflict("JOB_NOT_CANCELLABLE",
                    "Yalnızca QUEUED durumundaki iş iptal edilebilir (mevcut: " + job.getStatus() + ").");
        }
        job.setStatus(EdefterJobStatus.CANCELLED);
        job.setFinishedAt(LocalDateTime.now());
        return jobRepository.save(job);
    }

    // ── durum güncelleme (EdefterJobExecutor'dan çağrılır - ayrı bean, proxy devrede) ──
    //
    // NOT: REQUIRES_NEW DEĞİL, düz REQUIRED. {@link EdefterJobExecutor#runNow} @Async
    // {@code launch}'tan (çevreleyen transaction YOK) çağrıldığından her metod zaten kendi
    // transaction'ını açıp COMMIT eder - REQUIRES_NEW ile aynı "runner çökse bile FAILED kalır"
    // etkisi. Düz REQUIRED, testlerin (@Transactional) enqueue+runNow'u tek transaction'da
    // çalıştırıp rollback edebilmesini de sağlar.

    /** @return false = job zaten QUEUED değil (çift yürütme); true = RUNNING'e alındı. */
    @Transactional
    public boolean markRunning(String jobId) {
        EdefterJob j = jobRepository.findByJobId(jobId).orElse(null);
        if (j == null || j.getStatus() != EdefterJobStatus.QUEUED) {
            return false;
        }
        j.setStatus(EdefterJobStatus.RUNNING);
        j.setStartedAt(LocalDateTime.now());
        jobRepository.save(j);
        return true;
    }

    @Transactional
    public void markFinished(String jobId, EdefterJobStatus status, long startedNanos,
            String errorCode, String errorMessage, String summary) {
        EdefterJob j = jobRepository.findByJobId(jobId).orElse(null);
        if (j == null) {
            return;
        }
        j.setStatus(status);
        j.setFinishedAt(LocalDateTime.now());
        j.setDurationMs(Duration.ofNanos(System.nanoTime() - startedNanos).toMillis());
        j.setErrorCode(errorCode);
        j.setErrorMessage(errorMessage);
        if (summary != null) {
            j.setProgressJson("{\"summary\":" + jsonString(summary) + "}");
        }
        jobRepository.save(j);
        auditLogService.edefter(
                status == EdefterJobStatus.FAILED ? AuditSeverity.WARNING : AuditSeverity.INFO,
                j.getCompanyId(), "EDEFTER_JOB_" + status.name(),
                j.getOperation() + " -> " + status + (errorCode != null ? " [" + errorCode + "] " + errorMessage : ""),
                "EdefterJob", j.getId(), j.getCreatedBy(), "JOB_" + status.name(), null, null,
                j.getCorrelationId(), j.getJobId());
    }

    @Transactional(readOnly = true)
    public EdefterJob loadByJobId(String jobId) {
        return jobRepository.findByJobId(jobId).orElse(null);
    }

    public Map<String, Object> parseParams(String json) {
        return readParams(json);
    }

    // ── stuck-job süpürme (spec §73) ─────────────────────────────────────────

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.SystemParameterService systemParameterService;


    /** Her şirketin EDEFTER_STUCK_JOB_MINUTES değerine göre takılı işleri süpürür. */
    @Transactional
    public int sweepStuckJobs() {
        return sweep(companyId -> LocalDateTime.now().minusMinutes(
                systemParameterService.getInteger(companyId, "EDEFTER_STUCK_JOB_MINUTES", 30)));
    }

    @Transactional
    public int sweepStuckJobs(LocalDateTime cutoff) {
        return sweep(companyId -> cutoff);
    }

    private int sweep(java.util.function.Function<Long, LocalDateTime> cutoffOf) {
        List<EdefterJob> running = jobRepository.findByStatusIn(List.of(EdefterJobStatus.RUNNING));
        int swept = 0;
        for (EdefterJob j : running) {
            if (j.getStartedAt() != null && j.getStartedAt().isBefore(cutoffOf.apply(j.getCompanyId()))) {
                j.setStatus(EdefterJobStatus.FAILED);
                j.setFinishedAt(LocalDateTime.now());
                j.setErrorCode("STUCK");
                j.setErrorMessage("İş " + cutoffOf.apply(j.getCompanyId()) + " tarihinden önce başladı ve tamamlanmadı - takılı kabul edildi.");
                jobRepository.save(j);
                auditLogService.edefter(AuditSeverity.WARNING, j.getCompanyId(), "EDEFTER_JOB_STUCK",
                        j.getOperation() + " takılı iş süpürüldü", "EdefterJob", j.getId(), null,
                        "JOB_STUCK", null, null, j.getCorrelationId(), j.getJobId());
                swept++;
            }
        }
        return swept;
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private String canonicalJson(Map<String, Object> params) {
        try {
            return objectMapper.writeValueAsString(new TreeMap<>(params == null ? Map.of() : params));
        } catch (Exception e) {
            return String.valueOf(params);
        }
    }

    private String writeJson(Map<String, Object> params) {
        try {
            return objectMapper.writeValueAsString(params == null ? Map.of() : params);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readParams(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static String jsonString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
