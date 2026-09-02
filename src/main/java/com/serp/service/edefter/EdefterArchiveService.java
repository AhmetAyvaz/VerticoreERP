package com.serp.service.edefter;

import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterArchiveRecord;
import com.serp.domain.edefter.EdefterArtifact;
import com.serp.domain.edefter.EdefterEnums.ArchiveCopyType;
import com.serp.domain.edefter.EdefterEnums.ArchiveVerifyResult;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.edefter.EdefterArchiveRecordRepository;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.AuditLogService;
import com.serp.service.SystemParameterService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 9 - spec §41-44. e-Defter arşivi.
 *
 * <ul>
 *   <li>GİB onaylı dönem → tüm artifact'ler {@code edefter_archive_records}'a PRIMARY kopya
 *       (storage_key + o andaki sha256 + retention). {@code EDEFTER_SECONDARY_STORAGE_ROOT}
 *       tanımlıysa SECONDARY kopya da oluşturulur (spec §43 - birincil sorumluluğu kaldırmaz).</li>
 *   <li>Saklama süresi {@code RETENTION_YEARS} kuralından ({@code edefter_rule_versions}) -
 *       kodda HARD-CODE EDİLMEZ (spec §42).</li>
 *   <li>{@link #verifyIntegrity} (spec §44): saklanan hash vs güncel hash → OK/MISMATCH/MISSING;
 *       uyuşmazlıkta CRITICAL audit {@code ARCHIVE_INTEGRITY_FAILURE}.</li>
 * </ul>
 */
@Service
public class EdefterArchiveService {

    private static final Logger log = LoggerFactory.getLogger(EdefterArchiveService.class);

    private final EdefterPeriodRepository periodRepository;
    private final EdefterArtifactRepository artifactRepository;
    private final EdefterArchiveRecordRepository archiveRepository;
    private final EdefterArtifactStorage storage;
    private final EdefterTechnicalRuleProvider ruleProvider;
    private final SystemParameterService systemParameterService;
    private final EdefterStateTransitionService stateTransitionService;
    private final AuditLogService auditLogService;

    public EdefterArchiveService(
            EdefterPeriodRepository periodRepository,
            EdefterArtifactRepository artifactRepository,
            EdefterArchiveRecordRepository archiveRepository,
            EdefterArtifactStorage storage,
            EdefterTechnicalRuleProvider ruleProvider,
            SystemParameterService systemParameterService,
            EdefterStateTransitionService stateTransitionService,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.artifactRepository = artifactRepository;
        this.archiveRepository = archiveRepository;
        this.storage = storage;
        this.ruleProvider = ruleProvider;
        this.systemParameterService = systemParameterService;
        this.stateTransitionService = stateTransitionService;
        this.auditLogService = auditLogService;
    }

    public record ArchiveResult(int primaryCopies, int secondaryCopies) {}

    @Transactional
    public ArchiveResult archive(Long companyId, Long periodId, Long userId, String jobId, String correlationId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));
        if (!List.of(EdefterState.ARCHIVING, EdefterState.GIB_APPROVED, EdefterState.ARCHIVE_FAILED)
                .contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_ARCHIVE",
                    "Arşivleme yalnızca GİB onaylı (GIB_APPROVED / ARCHIVING / ARCHIVE_FAILED) dönemde yapılır (mevcut: "
                            + period.getStatus() + ").");
        }
        if (period.getStatus() != EdefterState.ARCHIVING) {
            stateTransitionService.transition(period, EdefterState.ARCHIVING, userId, "Arşivleme başladı", jobId, correlationId);
        }

        LocalDate asOf = period.getEndDate();
        long retentionYears = ruleProvider.longValue(companyId, "RETENTION_YEARS", asOf, 10);
        String retentionRuleVersion = ruleProvider.versionLabel(companyId, "RETENTION_YEARS", asOf);
        String retentionPolicy = "STATUTORY_" + retentionYears + "Y";
        LocalDate retainUntil = asOf.plusYears(retentionYears);
        String secondaryRoot = systemParameterService.getString(companyId, "EDEFTER_SECONDARY_STORAGE_ROOT", "");

        List<EdefterArtifact> artifacts = artifactRepository.findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(periodId);
        int primary = 0;
        int secondary = 0;
        for (EdefterArtifact a : artifacts) {
            String liveHash = storage.currentHashUnder(null, a.getStorageKey());
            if (liveHash == null) {
                throw EdefterException.conflict("ARCHIVE_SOURCE_MISSING",
                        "Arşivlenecek dosya diskte yok: " + a.getFileName());
            }
            if (!liveHash.equals(a.getSha256Hash())) {
                throw EdefterException.conflict("ARCHIVE_INTEGRITY_FAILURE",
                        "Arşivleme öncesi bütünlük hatası: " + a.getFileName() + " hash'i kayıttakiyle uyuşmuyor.");
            }
            primary += upsertRecord(companyId, periodId, a, ArchiveCopyType.PRIMARY, a.getStorageKey(),
                    liveHash, retentionPolicy, retentionRuleVersion, retainUntil);

            if (secondaryRoot != null && !secondaryRoot.isBlank()) {
                var copied = storage.copyToSecondary(secondaryRoot, a.getStorageKey());
                secondary += upsertRecord(companyId, periodId, a, ArchiveCopyType.SECONDARY, copied.storageKey(),
                        copied.sha256(), retentionPolicy, retentionRuleVersion, retainUntil);
            }
        }

        stateTransitionService.transition(period, EdefterState.ARCHIVED, userId,
                primary + " birincil + " + secondary + " ikincil arşiv kaydı (saklama: " + retainUntil + ")",
                jobId, correlationId);
        auditLogService.edefter(AuditSeverity.INFO, companyId, "EDEFTER_ARCHIVED",
                "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " arşivlendi: "
                        + primary + " birincil, " + secondary + " ikincil (saklama " + retainUntil + ")",
                "EdefterPeriod", periodId, userId, "ARCHIVE", null, null, correlationId, jobId);
        return new ArchiveResult(primary, secondary);
    }

    private int upsertRecord(Long companyId, Long periodId, EdefterArtifact a, ArchiveCopyType copyType,
            String storageKey, String hash, String policy, String ruleVersion, LocalDate retainUntil) {
        EdefterArchiveRecord rec = archiveRepository.findByArtifactId(a.getId()).stream()
                .filter(r -> r.getCopyType() == copyType).findFirst().orElseGet(EdefterArchiveRecord::new);
        boolean isNew = rec.getId() == null;
        rec.setCompanyId(companyId);
        rec.setPeriodId(periodId);
        rec.setArtifactId(a.getId());
        rec.setCopyType(copyType);
        rec.setStorageKey(storageKey);
        rec.setSha256Hash(hash);
        rec.setRetentionPolicy(policy);
        rec.setRetentionRuleVersion(ruleVersion);
        rec.setRetainUntil(retainUntil);
        rec.setLastVerifiedAt(LocalDateTime.now());
        rec.setLastVerifyResult(ArchiveVerifyResult.OK);
        archiveRepository.save(rec);
        return isNew ? 1 : 0;
    }

    // ── bütünlük taraması (spec §44) ────────────────────────────────────────

    public record IntegrityReport(int checked, int ok, int mismatch, int missing) {}

    @Transactional
    public IntegrityReport verifyIntegrity(Long companyId, Long periodId) {
        String secondaryRoot = systemParameterService.getString(companyId, "EDEFTER_SECONDARY_STORAGE_ROOT", "");
        List<EdefterArchiveRecord> records = archiveRepository.findByPeriodId(periodId).stream()
                .filter(r -> companyId.equals(r.getCompanyId()))
                .toList();
        int ok = 0;
        int mismatch = 0;
        int missing = 0;
        for (EdefterArchiveRecord r : records) {
            String root = r.getCopyType() == ArchiveCopyType.SECONDARY ? secondaryRoot : null;
            String live = storage.currentHashUnder(root, r.getStorageKey());
            ArchiveVerifyResult result;
            if (live == null) {
                result = ArchiveVerifyResult.MISSING;
                missing++;
            } else if (live.equals(r.getSha256Hash())) {
                result = ArchiveVerifyResult.OK;
                ok++;
            } else {
                result = ArchiveVerifyResult.MISMATCH;
                mismatch++;
            }
            r.setLastVerifiedAt(LocalDateTime.now());
            r.setLastVerifyResult(result);
            archiveRepository.save(r);
            if (result != ArchiveVerifyResult.OK) {
                auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "ARCHIVE_INTEGRITY_FAILURE",
                        "e-Defter arşiv bütünlük hatası: " + r.getStorageKey() + " (" + r.getCopyType() + ") → " + result,
                        "EdefterArchiveRecord", r.getId(), null, "INTEGRITY_" + result, null, null, null, null);
                log.error("e-Defter ARCHIVE_INTEGRITY_FAILURE: {} ({}) → {}", r.getStorageKey(), r.getCopyType(), result);
            }
        }
        return new IntegrityReport(records.size(), ok, mismatch, missing);
    }
}
