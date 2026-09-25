package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterPrecheckResultRepository;
import com.serp.security.CurrentUser;
import com.serp.service.edefter.EdefterArchiveService;
import com.serp.service.edefter.EdefterArtifactStorage;
import com.serp.service.UserPermissionService;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterJobService;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterStateTransitionService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - spec §51. e-Defter yaşam döngüsü aksiyonları (ağır işlemler
 * 202 + job_id döndürür - spec §48). Bu turda: ön kontrol.
 */
@RestController
@RequestMapping("/api/v1/edefter")
public class EdefterController {

    private final EdefterPeriodService periodService;
    private final EdefterStateTransitionService stateTransitionService;
    private final EdefterJobService jobService;
    private final EdefterPrecheckResultRepository precheckResultRepository;
    private final EdefterArtifactRepository artifactRepository;
    private final EdefterArtifactStorage artifactStorage;
    private final EdefterArchiveService archiveService;
    private final UserPermissionService userPermissionService;
    private final com.serp.service.edefter.EdefterNumberingEngine numberingEngine;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.CompanyRepository companyRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.edefter.EdefterInventoryService inventoryService;

    public EdefterController(
            EdefterPeriodService periodService,
            EdefterStateTransitionService stateTransitionService,
            EdefterJobService jobService,
            EdefterPrecheckResultRepository precheckResultRepository,
            EdefterArtifactRepository artifactRepository,
            EdefterArtifactStorage artifactStorage,
            EdefterArchiveService archiveService,
            UserPermissionService userPermissionService,
            com.serp.service.edefter.EdefterNumberingEngine numberingEngine) {
        this.periodService = periodService;
        this.stateTransitionService = stateTransitionService;
        this.jobService = jobService;
        this.precheckResultRepository = precheckResultRepository;
        this.artifactRepository = artifactRepository;
        this.artifactStorage = artifactStorage;
        this.archiveService = archiveService;
        this.userPermissionService = userPermissionService;
        this.numberingEngine = numberingEngine;
    }

    /** bkz. kullanıcı talebi ("kilitlemeden önce içerik önizlemesi") - salt-okunur, HERHANGİ bir
     * dönem durumunda çağrılabilir (kilitleme/numaralandırma gibi kalıcı bir etkisi yoktur).
     * Gösterilen numaralar TAHMİNİDİR - gerçek numaralandırmaya kadar arada yeni fiş eklenir/
     * silinirse değişebilir. */
    @GetMapping("/periods/{periodId}/preview")
    public com.serp.service.edefter.EdefterNumberingEngine.PreviewResult preview(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        return numberingEngine.preview(u.companyId(), periodId);
    }

    /** spec §51 - Precheck. Dönemi PRECHECK_RUNNING'e taşır, işi kuyruğa alır. */
    @PostMapping("/periods/{periodId}/pre-check")
    public ResponseEntity<Map<String, Object>> preCheck(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        requireNode(u.userId(), "EDEFTER.PRECHECK");
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);

        if (!List.of(EdefterState.DRAFT, EdefterState.PRECHECK_FAILED, EdefterState.PRECHECK_PASSED)
                .contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_PRECHECK",
                    "Ön kontrol yalnızca DRAFT / PRECHECK_FAILED / PRECHECK_PASSED durumundan başlatılabilir (mevcut: "
                            + period.getStatus() + ").");
        }

        stateTransitionService.transition(period, EdefterState.PRECHECK_RUNNING, u.userId(),
                "Ön kontrol başlatıldı", null, null);
        var job = jobService.enqueue(u.companyId(), u.userId(), EdefterJobOperation.EDEFTER_PRECHECK, periodId, Map.of());

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACCEPTED",
                "jobId", job.getJobId(),
                "periodId", periodId));
    }

    /** spec §51 - Numbering + Lock. Müteselsil numaralandırma + dönem kilidi (spec §14-17).
     * APPROVE seviyesi + {@code EDEFTER.NUMBER} düğümü (görev ayrılığı). */
    @PostMapping("/periods/{periodId}/lock-and-number")
    public ResponseEntity<Map<String, Object>> lockAndNumber(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        requireNode(u.userId(), "EDEFTER.NUMBER");
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        if (period.getStatus() != EdefterState.PRECHECK_PASSED) {
            throw EdefterException.conflict("INVALID_STATE_FOR_NUMBERING",
                    "Numaralandırma yalnızca PRECHECK_PASSED durumundan başlatılabilir (mevcut: " + period.getStatus() + ").");
        }
        var job = jobService.enqueue(u.companyId(), u.userId(), EdefterJobOperation.EDEFTER_NUMBERING, periodId, Map.of());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACCEPTED", "jobId", job.getJobId(), "periodId", periodId));
    }

    /** spec §51 - Generate (XML + berat). LOCKED/GENERATION_FAILED/GENERATED/GIB_REJECTED → job. */
    @PostMapping("/periods/{periodId}/generate")
    public ResponseEntity<Map<String, Object>> generate(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        requireNode(u.userId(), "EDEFTER.GENERATE");
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        if (!List.of(EdefterState.LOCKED, EdefterState.GENERATION_FAILED, EdefterState.GENERATED, EdefterState.GIB_REJECTED)
                .contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_GENERATION",
                    "XML üretimi yalnızca LOCKED / GENERATION_FAILED / GENERATED / GIB_REJECTED durumundan başlatılabilir "
                            + "(mevcut: " + period.getStatus() + ").");
        }
        var job = jobService.enqueue(u.companyId(), u.userId(),
                com.serp.domain.edefter.EdefterEnums.EdefterJobOperation.EDEFTER_GENERATION, periodId, Map.of());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACCEPTED", "jobId", job.getJobId(), "periodId", periodId));
    }

    /** spec §51 - Sign. GENERATED/SIGNING_FAILED/GIB_REJECTED → job (APPROVE + EDEFTER.SIGN). */
    @PostMapping("/periods/{periodId}/sign")
    public ResponseEntity<Map<String, Object>> sign(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        requireNode(u.userId(), "EDEFTER.SIGN");
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        if (!List.of(EdefterState.GENERATED, EdefterState.SIGNING_FAILED, EdefterState.GIB_REJECTED)
                .contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_SIGNING",
                    "İmzalama yalnızca GENERATED / SIGNING_FAILED / GIB_REJECTED durumundan başlatılabilir "
                            + "(mevcut: " + period.getStatus() + ").");
        }
        var job = jobService.enqueue(u.companyId(), u.userId(),
                com.serp.domain.edefter.EdefterEnums.EdefterJobOperation.EDEFTER_SIGNING, periodId, Map.of());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACCEPTED", "jobId", job.getJobId(), "periodId", periodId));
    }

    /** spec §51 - Submit. SIGNED/GIB_REJECTED → job (APPROVE + EDEFTER.SUBMIT). */
    @PostMapping("/periods/{periodId}/submit")
    public ResponseEntity<Map<String, Object>> submit(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        requireNode(u.userId(), "EDEFTER.SUBMIT");
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        if (!List.of(EdefterState.SIGNED, EdefterState.GIB_REJECTED).contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_SUBMISSION",
                    "Gönderim yalnızca SIGNED / GIB_REJECTED durumundan başlatılabilir (mevcut: " + period.getStatus() + ").");
        }
        var job = jobService.enqueue(u.companyId(), u.userId(),
                com.serp.domain.edefter.EdefterEnums.EdefterJobOperation.EDEFTER_SUBMISSION, periodId, Map.of());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACCEPTED", "jobId", job.getJobId(), "periodId", periodId));
    }

    /** spec §51 - GİB Status. Sorgu işini kuyruğa alır. */
    @GetMapping("/periods/{periodId}/submission-status")
    public ResponseEntity<Map<String, Object>> submissionStatus(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        if (!List.of(EdefterState.SUBMITTED, EdefterState.GIB_PROCESSING).contains(period.getStatus())) {
            return ResponseEntity.ok(Map.of("periodStatus", period.getStatus().name(),
                    "note", "GİB durum sorgusu yalnızca SUBMITTED / GIB_PROCESSING durumunda çalıştırılır."));
        }
        var job = jobService.enqueue(u.companyId(), u.userId(),
                com.serp.domain.edefter.EdefterEnums.EdefterJobOperation.EDEFTER_GIB_STATUS_CHECK, periodId, Map.of());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACCEPTED", "jobId", job.getJobId(), "periodId", periodId));
    }

    /** spec §51 - Artifacts. */
    @GetMapping("/periods/{periodId}/artifacts")
    public List<EdefterArtifactDto> artifacts(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        periodService.getPeriod(u.companyId(), periodId); // ownership
        return artifactRepository.findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(periodId).stream()
                .map(EdefterArtifactDto::of).toList();
    }

    /** spec §51 - Archive. GİB onaylı dönem → job (APPROVE seviyesi + EDEFTER.ARCHIVE). */
    @PostMapping("/periods/{periodId}/archive")
    public ResponseEntity<Map<String, Object>> archive(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        requireNode(u.userId(), "EDEFTER.ARCHIVE");
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        if (!List.of(EdefterState.GIB_APPROVED, EdefterState.ARCHIVE_FAILED, EdefterState.ARCHIVING)
                .contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_ARCHIVE",
                    "Arşivleme yalnızca GİB onaylı dönemde yapılır (mevcut: " + period.getStatus() + ").");
        }
        var job = jobService.enqueue(u.companyId(), u.userId(),
                com.serp.domain.edefter.EdefterEnums.EdefterJobOperation.EDEFTER_ARCHIVE, periodId, Map.of());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACCEPTED", "jobId", job.getJobId(), "periodId", periodId));
    }

    /** spec §44 - manuel arşiv bütünlük taraması. */
    @PostMapping("/periods/{periodId}/verify-archive")
    public Map<String, Object> verifyArchive(@PathVariable Long periodId) {
        var u = CurrentUser.get();
        periodService.getPeriod(u.companyId(), periodId);
        var r = archiveService.verifyIntegrity(u.companyId(), periodId);
        return Map.of("checked", r.checked(), "ok", r.ok(), "mismatch", r.mismatch(), "missing", r.missing());
    }

    /** İmzalı defter + berat dosyalarını GİB'in resmî adlarıyla (VKN-YYYYMM-Y/YB/K/KB-PARÇA.xml) tek zip'te indirir; e-Defter Uygulaması'na yüklenir. */
    @GetMapping("/periods/{periodId}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long periodId) throws java.io.IOException {
        var u = CurrentUser.get();
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        String vkn = companyRepository.findById(u.companyId()).map(c -> c.getTaxNumber()).orElse("");
        var signed = artifactRepository.findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(periodId).stream()
                .filter(a -> a.getGenerationRunId() != null && a.getGenerationRunId().equals(period.getGenerationRunId()))
                .filter(a -> switch (a.getArtifactType()) {
                    case JOURNAL_XML_SIGNED, GENERAL_LEDGER_XML_SIGNED, JOURNAL_BERAT_SIGNED, GENERAL_LEDGER_BERAT_SIGNED, DEFTER_RAPORU_SIGNED -> true;
                    default -> false;
                }).toList();
        if (signed.isEmpty()) {
            throw EdefterException.conflict("NOT_SIGNED", "İndirilecek imzalı dosya yok: önce yerel imza ile imzalayın.");
        }
        long journalParts = signed.stream().filter(a -> a.getArtifactType() == com.serp.domain.edefter.EdefterEnums.EdefterArtifactType.JOURNAL_XML_SIGNED).count();
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(bos)) {
            for (var a : signed) {
                String type = switch (a.getArtifactType()) {
                    case JOURNAL_XML_SIGNED -> "Y";
                    case GENERAL_LEDGER_XML_SIGNED -> "K";
                    case JOURNAL_BERAT_SIGNED -> "YB";
                    case DEFTER_RAPORU_SIGNED -> "DR";
                    default -> "KB";
                };
                boolean journal = type.startsWith("Y");
                String name = com.serp.service.edefter.EdefterSchematron.officialName(vkn, period.getPeriodYear(), period.getPeriodMonth(), type,
                        journal && journalParts > 1 ? a.getPartNumber() : 0);
                zip.putNextEntry(new java.util.zip.ZipEntry(name));
                zip.write(artifactStorage.readBytes(a.getStorageKey()));
                zip.closeEntry();
            }
        }
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + vkn + "-" + period.getPeriodYear() + String.format("%02d", period.getPeriodMonth()) + "-edefter.zip\"")
                .header("Content-Type", "application/zip").body(bos.toByteArray());
    }

    /** Envanter Defteri + Beratı: seçilen tarihteki bilanço bakiyelerinden, yerel imzayla imzalı zip (VKN-YYYYMM-E/EB-000000.xml). */
    @GetMapping("/inventory/export")
    public ResponseEntity<byte[]> inventoryExport(@RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate date) {
        var u = CurrentUser.get();
        byte[] zip = inventoryService.exportSignedZip(u.companyId(), date);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"envanter-" + date + ".zip\"")
                .header("Content-Type", "application/zip").body(zip);
    }

    /** spec §51 - Download. */
    @GetMapping("/artifacts/{artifactId}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long artifactId) {
        var u = CurrentUser.get();
        var artifact = artifactRepository.findByIdAndCompanyId(artifactId, u.companyId())
                .orElseThrow(() -> EdefterException.notFound("ARTIFACT_NOT_FOUND", "Artifact bulunamadı: " + artifactId));
        byte[] body = artifactStorage.readBytes(artifact.getStorageKey());
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + artifact.getFileName() + "\"")
                .header("Content-Type", artifact.getMimeType())
                .header("X-Edefter-Sha256", artifact.getSha256Hash())
                .body(body);
    }

    /** En son (ya da verilen {@code runId}) ön kontrol bulguları. */
    @GetMapping("/periods/{periodId}/pre-check-results")
    public List<EdefterPrecheckResultDto> preCheckResults(
            @PathVariable Long periodId, @RequestParam(required = false) Long runId) {
        var u = CurrentUser.get();
        EdefterPeriod period = periodService.getPeriod(u.companyId(), periodId);
        Long effectiveRun = runId != null ? runId : period.getPrecheckRunId();
        if (effectiveRun == null) {
            return List.of();
        }
        return precheckResultRepository.findByRunIdOrderByIdAsc(effectiveRun).stream()
                .filter(r -> u.companyId().equals(r.getCompanyId()))
                .map(EdefterPrecheckResultDto::of)
                .toList();
    }

    private void requireNode(Long userId, String key) {
        if (!userPermissionService.hasPermission(userId, key)) {
            throw new EdefterException("EDEFTER_PERMISSION_REQUIRED", HttpStatus.FORBIDDEN,
                    "Bu işlem için " + key + " yetkisi gereklidir.");
        }
    }
}
