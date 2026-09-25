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

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.CompanyRepository companyRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.JournalEntryRepository journalEntryRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private EdefterOutputValidator outputValidator;
    @org.springframework.beans.factory.annotation.Autowired
    private EdefterBeratGenerator beratGenerator;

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
        if (provider instanceof LocalPkcs12SignerProvider local) {
            return signWithLocalKey(period, local, userId, jobId, correlationId);
        }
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

    /**
     * Yerel PKCS#12 ile GİB uyumlu imza: defter (Y/K) dosyaları zarflı XAdES ile imzalanır, imza değeri berata taşınır, berat da
     * imzalanır. İmzalı dosyalar yeni (değişmez) artifact olarak saklanır; her biri resmî XSD + TÜM resmî Schematron kurallarından
     * (imza dahil) geçmiyorsa imzalama başarısız olur. Yüklenecek dosyalar için bkz. dönem "export" ucu.
     */
    private SigningResult signWithLocalKey(EdefterPeriod period, LocalPkcs12SignerProvider local, Long userId, String jobId, String correlationId) {
        Long companyId = period.getCompanyId();
        Long periodId = period.getId();
        var key = local.load(companyId);
        var company = companyRepository.findById(companyId)
                .orElseThrow(() -> EdefterException.notFound("COMPANY_NOT_FOUND", "Şirket bulunamadı: " + companyId));
        var entries = journalEntryRepository.findByEdefterPeriodIdOrderByEdefterJournalNumberAsc(periodId);
        List<EdefterArtifact> defters = artifactRepository.findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(periodId).stream()
                .filter(a -> a.getGenerationRunId() != null && a.getGenerationRunId().equals(period.getGenerationRunId()))
                .filter(a -> a.getArtifactType() == EdefterArtifactType.JOURNAL_XML || a.getArtifactType() == EdefterArtifactType.GENERAL_LEDGER_XML)
                .toList();
        if (defters.isEmpty()) {
            throw EdefterException.conflict("NO_BERAT_TO_SIGN", "İmzalanacak defter bulunamadı - önce XML/berat üretimi (generate) yapılmalı.");
        }
        long parts = defters.stream().filter(a -> a.getArtifactType() == EdefterArtifactType.JOURNAL_XML).count();
        int signed = 0;
        for (EdefterArtifact defter : defters) {
            boolean journal = defter.getArtifactType() == EdefterArtifactType.JOURNAL_XML;
            String xml = new String(storage.readBytes(defter.getStorageKey()), java.nio.charset.StandardCharsets.UTF_8);
            try {
                var signedDefter = EdefterXadesSigner.signDefter(xml, key.privateKey(), key.certificate());
                String defterName = EdefterSchematron.officialName(company.getTaxNumber(), period.getPeriodYear(), period.getPeriodMonth(),
                        journal ? "Y" : "K", journal && parts > 1 ? defter.getPartNumber() : 0);
                outputValidator.assertSignedCompliant(journal ? EdefterSchematron.Kind.YEVMIYE : EdefterSchematron.Kind.KEBIR, defterName, signedDefter.xml());
                EdefterArtifact signedArt = storeSigned(defter, journal ? EdefterArtifactType.JOURNAL_XML_SIGNED : EdefterArtifactType.GENERAL_LEDGER_XML_SIGNED,
                        defter.getFileName().replace(".xml", "-signed.xml"), signedDefter.xml(), period);

                String nosign = beratGenerator.generateBerat(signedDefter.xml(), signedArt, entries, journal);
                String signedBerat = EdefterXadesSigner.signBerat(nosign, signedDefter.signatureValue(), key.privateKey(), key.certificate());
                String beratName = EdefterSchematron.officialName(company.getTaxNumber(), period.getPeriodYear(), period.getPeriodMonth(),
                        journal ? "YB" : "KB", journal && parts > 1 ? defter.getPartNumber() : 0);
                outputValidator.assertSignedCompliant(EdefterSchematron.Kind.BERAT, beratName, signedBerat);
                EdefterArtifact beratArt = storeSigned(defter, journal ? EdefterArtifactType.JOURNAL_BERAT_SIGNED : EdefterArtifactType.GENERAL_LEDGER_BERAT_SIGNED,
                        defter.getFileName().replace(".xml", "-berat-signed.xml"), signedBerat, period);

                EdefterSignature sig = new EdefterSignature();
                sig.setCompanyId(companyId);
                sig.setPeriodId(periodId);
                sig.setArtifactId(beratArt.getId());
                sig.setSha256Hash(beratArt.getSha256Hash());
                sig.setSignatureValue(signedDefter.signatureValue());
                sig.setSignatureFormat("XAdES-BES-ENVELOPED");
                sig.setSignatureAlgorithm("RSA-SHA256");
                sig.setCertificateSerial(key.certificate().getSerialNumber().toString());
                sig.setCertificateSubject(key.certificate().getSubjectX500Principal().getName());
                sig.setCertificateValidFrom(key.certificate().getNotBefore().toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDateTime());
                sig.setCertificateValidTo(key.certificate().getNotAfter().toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDateTime());
                sig.setSignedAt(LocalDateTime.now());
                sig.setSignerProvider(local.type());
                signatureRepository.save(sig);
                signed++;
            } catch (EdefterException e) {
                throw e;
            } catch (Exception e) {
                throw EdefterException.conflict("SIGNATURE_FAILED", "Yerel imzalama başarısız: " + e.getMessage());
            }
        }
        // Defter Raporu (varsa): zarflı XAdES ile imzalanır
        for (EdefterArtifact dr : artifactRepository.findByPeriodIdAndArtifactType(periodId, EdefterArtifactType.DEFTER_RAPORU).stream()
                .filter(a -> a.getGenerationRunId() != null && a.getGenerationRunId().equals(period.getGenerationRunId())).toList()) {
            try {
                String signedDr = EdefterXadesSigner.signRapor(new String(storage.readBytes(dr.getStorageKey()), java.nio.charset.StandardCharsets.UTF_8),
                        key.privateKey(), key.certificate());
                outputValidator.assertSignedCompliant(EdefterSchematron.Kind.RAPOR, EdefterSchematron.officialName(company.getTaxNumber(),
                        period.getPeriodYear(), period.getPeriodMonth(), "DR", 0), signedDr);
                storeSigned(dr, EdefterArtifactType.DEFTER_RAPORU_SIGNED, dr.getFileName().replace(".xml", "-signed.xml"), signedDr, period);
            } catch (EdefterException e) {
                throw e;
            } catch (Exception e) {
                throw EdefterException.conflict("SIGNATURE_FAILED", "Defter Raporu imzalanamadı: " + e.getMessage());
            }
        }
        beratRepository.findByPeriodId(periodId).forEach(b -> {
            b.setStatus(EdefterBeratStatus.SIGNED);
            b.setSignatureMetadataJson("{\"provider\":\"LOCAL_PKCS12\",\"format\":\"XAdES-BES-ENVELOPED\"}");
            beratRepository.save(b);
        });
        period.setSigningRunId(jobId == null ? null : (long) jobId.hashCode());
        period.setUpdatedAt(LocalDateTime.now());
        periodRepository.save(period);
        stateTransitionService.transition(period, EdefterState.SIGNED, userId, signed + " defter + berat imzalandı (LOCAL_PKCS12)", jobId, correlationId);
        auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "EDEFTER_SIGNED",
                "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " defter ve beratlar yerel PKCS#12 ile imzalandı: " + signed,
                "EdefterPeriod", periodId, userId, "SIGN", null, null, correlationId, jobId);
        return new SigningResult(signed, local.type().name());
    }

    private EdefterArtifact storeSigned(EdefterArtifact source, EdefterArtifactType type, String fileName, String xml, EdefterPeriod period) {
        var stored = storage.writeText(period.getCompanyId(), period.getId(), fileName, xml);
        EdefterArtifact a = new EdefterArtifact();
        a.setCompanyId(period.getCompanyId());
        a.setPeriodId(period.getId());
        a.setArtifactType(type);
        a.setBookType(source.getBookType());
        a.setPartNumber(source.getPartNumber());
        a.setFileName(fileName);
        a.setStorageKey(stored.storageKey());
        a.setMimeType("application/xml");
        a.setFileSize(stored.size());
        a.setSha256Hash(stored.sha256());
        a.setGeneratorVersion(source.getGeneratorVersion());
        a.setTechnicalVersion(source.getTechnicalVersion());
        a.setSchemaVersion(source.getSchemaVersion());
        a.setGenerationRunId(source.getGenerationRunId());
        a.setIsImmutable(true);
        return artifactRepository.save(a);
    }

    private static String safe(String s) {
        return s == null ? "" : s.replace("\"", "'");
    }
}
