package com.serp.service.edefter;

import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterArtifact;
import com.serp.domain.edefter.EdefterBerat;
import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.edefter.EdefterSignature;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterSignatureRepository;
import com.serp.service.AuditLogService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - spec §24-25. Berat imzalama.
 *
 * <p>Her berat artifact'i için: içeriğin SHA-256'sı + {@link SignerProvider#sign} sonucu
 * ({@code edefter_signatures}'a HASH / SIGNATURE / CERTIFICATE / TIMESTAMP AYRI alanlarda) +
 * {@code edefter_berats} durumu SIGNED. Sağlayıcı yapılandırılmadıysa {@code
 * SIGNER_NOT_CONFIGURED} → runner dönemi SIGNING_FAILED'a taşır.
 */
@Service
public class EdefterSigningService {

    private final EdefterPeriodRepository periodRepository;
    private final EdefterArtifactRepository artifactRepository;
    private final EdefterBeratRepository beratRepository;
    private final EdefterSignatureRepository signatureRepository;
    private final EdefterArtifactStorage storage;
    private final EdefterCryptoService cryptoService;
    private final SignerProviderRegistry signerRegistry;
    private final EdefterStateTransitionService stateTransitionService;
    private final AuditLogService auditLogService;

    public EdefterSigningService(
            EdefterPeriodRepository periodRepository,
            EdefterArtifactRepository artifactRepository,
            EdefterBeratRepository beratRepository,
            EdefterSignatureRepository signatureRepository,
            EdefterArtifactStorage storage,
            EdefterCryptoService cryptoService,
            SignerProviderRegistry signerRegistry,
            EdefterStateTransitionService stateTransitionService,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.artifactRepository = artifactRepository;
        this.beratRepository = beratRepository;
        this.signatureRepository = signatureRepository;
        this.storage = storage;
        this.cryptoService = cryptoService;
        this.signerRegistry = signerRegistry;
        this.stateTransitionService = stateTransitionService;
        this.auditLogService = auditLogService;
    }

    public record SigningResult(int signedBerats, String providerType) {}

    @Transactional
    public SigningResult sign(Long companyId, Long periodId, Long userId, String jobId, String correlationId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));
        if (period.getStatus() != EdefterState.SIGNING) {
            throw EdefterException.conflict("INVALID_STATE_FOR_SIGNING",
                    "İmzalama SIGNING durumunda çağrılmalı (mevcut: " + period.getStatus() + ").");
        }

        SignerProvider provider = signerRegistry.resolve(companyId);
        List<EdefterArtifact> beratArtifacts = artifactRepository
                .findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(periodId).stream()
                .filter(a -> a.getGenerationRunId() != null && a.getGenerationRunId().equals(period.getGenerationRunId()))
                .filter(a -> a.getArtifactType() == EdefterArtifactType.JOURNAL_BERAT
                        || a.getArtifactType() == EdefterArtifactType.GENERAL_LEDGER_BERAT)
                .toList();
        if (beratArtifacts.isEmpty()) {
            throw EdefterException.conflict("NO_BERAT_TO_SIGN",
                    "İmzalanacak berat bulunamadı - önce XML/berat üretimi (generate) yapılmalı.");
        }

        int signed = 0;
        for (EdefterArtifact beratArt : beratArtifacts) {
            byte[] content = storage.readBytes(beratArt.getStorageKey());
            String hash = cryptoService.sha256Hex(content);
            if (!hash.equals(beratArt.getSha256Hash())) {
                throw EdefterException.conflict("ARTIFACT_INTEGRITY_FAILURE",
                        "Berat dosyasının hash'i kayıttakiyle uyuşmuyor: " + beratArt.getFileName());
            }
            var res = provider.sign(new SignerProvider.SignRequest(
                    companyId, beratArt.getId(), beratArt.getArtifactType().name(), content, hash));

            EdefterSignature sig = new EdefterSignature();
            sig.setCompanyId(companyId);
            sig.setPeriodId(periodId);
            sig.setArtifactId(beratArt.getId());
            sig.setSha256Hash(hash);                          // HASH (imza DEĞİL)
            sig.setSignatureValue(res.signatureValue());       // SIGNATURE (ayrı)
            sig.setSignatureFormat(res.signatureFormat());
            sig.setSignatureAlgorithm(res.signatureAlgorithm());
            sig.setCertificateSerial(res.certificateSerial()); // CERTIFICATE (ayrı)
            sig.setCertificateSubject(res.certificateSubject());
            sig.setCertificateValidFrom(res.certificateValidFrom());
            sig.setCertificateValidTo(res.certificateValidTo());
            sig.setSignedAt(res.signedAt() != null ? res.signedAt() : LocalDateTime.now());
            sig.setTimestampToken(res.timestampToken());       // TIMESTAMP (ayrı)
            sig.setTimestampedAt(res.timestampedAt());
            sig.setSignerProvider(provider.type());
            signatureRepository.save(sig);

            beratRepository.findByPeriodId(periodId).stream()
                    .filter(b -> b.getArtifactId() != null && b.getArtifactId().equals(beratArt.getId())
                            || (b.getBookType() == beratArt.getBookType() && b.getPartNumber().equals(beratArt.getPartNumber())))
                    .findFirst()
                    .ifPresent(b -> {
                        b.setStatus(EdefterBeratStatus.SIGNED);
                        b.setSignatureMetadataJson("{\"provider\":\"" + provider.type()
                                + "\",\"format\":\"" + safe(res.signatureFormat())
                                + "\",\"certSerial\":\"" + safe(res.certificateSerial()) + "\"}");
                        beratRepository.save(b);
                    });
            signed++;
        }

        period.setSigningRunId(jobId == null ? null : (long) jobId.hashCode());
        period.setUpdatedAt(LocalDateTime.now());
        periodRepository.save(period);

        stateTransitionService.transition(period, EdefterState.SIGNED, userId,
                signed + " berat imzalandı (" + provider.type() + ")", jobId, correlationId);
        auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "EDEFTER_SIGNED",
                "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " beratları imzalandı: "
                        + signed + " (" + provider.type() + ")",
                "EdefterPeriod", periodId, userId, "SIGN", null, null, correlationId, jobId);
        return new SigningResult(signed, provider.type().name());
    }

    private static String safe(String s) {
        return s == null ? "" : s.replace("\"", "'");
    }
}
