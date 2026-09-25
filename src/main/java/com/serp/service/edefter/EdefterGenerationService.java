package com.serp.service.edefter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.company.Company;
import com.serp.domain.edefter.EdefterArtifact;
import com.serp.domain.edefter.EdefterBerat;
import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterBookType;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.GenerationRunKind;
import com.serp.domain.edefter.EdefterGenerationRun;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.CompanyRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterGenerationRunRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.AuditLogService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 6 - spec §18-23, §37-38, §68-71. e-Defter XML + berat üretimi.
 *
 * <p>Akış: LOCKED (ya da yeniden üretim için GENERATION_FAILED/GENERATED) → GENERATING →
 * {@link EdefterGenerationRun} + input snapshot → Yevmiye XML (parçalı) + Defter-i Kebir XML →
 * well-formedness + business validasyon → dosyaları depola + {@code edefter_artifacts} →
 * berat üret + {@code edefter_berats} → GENERATED. GİB'e gönderilmiş artifact ÜZERİNE YAZILMAZ
 * (state machine engeller); yeniden üretim YENİ bir run + YENİ artifact üretir.
 */
@Service
public class EdefterGenerationService {

    private final EdefterPeriodRepository periodRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final CompanyRepository companyRepository;
    private final EdefterGenerationRunRepository generationRunRepository;
    private final EdefterArtifactRepository artifactRepository;
    private final EdefterBeratRepository beratRepository;
    private final EdefterXmlGenerator xmlGenerator;
    private final EdefterBeratGenerator beratGenerator;
    @org.springframework.beans.factory.annotation.Autowired
    private EdefterDefterRaporuGenerator raporGenerator;
    private final EdefterOutputValidator outputValidator;
    private final EdefterArtifactStorage storage;
    private final EdefterCryptoService cryptoService;
    private final EdefterTechnicalRuleProvider ruleProvider;
    private final EdefterStateTransitionService stateTransitionService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.ChartOfAccountRepository chartOfAccountRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.FiscalYearRepository fiscalYearRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.UserRepository userRepository;

    public EdefterGenerationService(
            EdefterPeriodRepository periodRepository,
            JournalEntryRepository journalEntryRepository,
            CompanyRepository companyRepository,
            EdefterGenerationRunRepository generationRunRepository,
            EdefterArtifactRepository artifactRepository,
            EdefterBeratRepository beratRepository,
            EdefterXmlGenerator xmlGenerator,
            EdefterBeratGenerator beratGenerator,
            EdefterOutputValidator outputValidator,
            EdefterArtifactStorage storage,
            EdefterCryptoService cryptoService,
            EdefterTechnicalRuleProvider ruleProvider,
            EdefterStateTransitionService stateTransitionService,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.companyRepository = companyRepository;
        this.generationRunRepository = generationRunRepository;
        this.artifactRepository = artifactRepository;
        this.beratRepository = beratRepository;
        this.xmlGenerator = xmlGenerator;
        this.beratGenerator = beratGenerator;
        this.outputValidator = outputValidator;
        this.storage = storage;
        this.cryptoService = cryptoService;
        this.ruleProvider = ruleProvider;
        this.stateTransitionService = stateTransitionService;
        this.auditLogService = auditLogService;
    }

    public record GenerationResult(long runId, int journalParts, int totalArtifacts, int berats,
            String journalContentHash) {}

    @Transactional
    public GenerationResult generate(Long companyId, Long periodId, Long userId, String jobId, String correlationId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));

        // Bu noktada dönem GENERATING olmalı (LOCKED→GENERATING geçişini çağıran - runner/controller -
        // AYRI transaction'da yapar; böylece generate() rollback olsa bile GENERATING durumu kalır
        // ve runner GENERATION_FAILED'a taşıyabilir).
        if (period.getStatus() != EdefterState.GENERATING) {
            throw EdefterException.conflict("INVALID_STATE_FOR_GENERATION",
                    "XML üretimi GENERATING durumunda çağrılmalı (mevcut: " + period.getStatus() + ").");
        }

        Company company = companyRepository.findById(companyId).orElse(null);
        List<JournalEntry> entries = journalEntryRepository.findByEdefterPeriodIdOrderByEdefterJournalNumberAsc(periodId);
        var asOf = period.getEndDate();
        long maxRecords = ruleProvider.longValue(companyId, "MAX_RECORD_COUNT", asOf, 0);
        long maxBytes = ruleProvider.longValue(companyId, "MAX_FILE_SIZE_BYTES", asOf, 0);
        String techVersion = ruleProvider.versionLabel(companyId, "XSD_VERSION", asOf);

        // ── input snapshot (spec §70) ──
        String journalContentHash = journalContentHash(entries);
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("journalNumbers", entries.stream().map(JournalEntry::getEdefterJournalNumber).toList());
        snapshot.put("journalEntryIds", entries.stream().map(JournalEntry::getId).toList());
        snapshot.put("entryCount", entries.size());
        snapshot.put("lineCount", entries.stream().mapToLong(e -> e.getLines().size()).sum());
        snapshot.put("contentHash", journalContentHash);
        snapshot.put("technicalRuleVersion", techVersion);
        snapshot.put("maxRecordCount", maxRecords);
        snapshot.put("maxFileSizeBytes", maxBytes);

        EdefterGenerationRun run = new EdefterGenerationRun();
        run.setCompanyId(companyId);
        run.setPeriodId(periodId);
        run.setRunKind(period.getGenerationRunId() != null ? GenerationRunKind.REGENERATION : GenerationRunKind.XML);
        run.setGeneratorVersion(EdefterXmlGenerator.GENERATOR_VERSION);
        run.setTechnicalRuleVersion(techVersion);
        run.setSchemaVersion(techVersion);
        run.setInputSnapshotJson(writeJson(snapshot));
        run.setCreatedBy(userId);
        EdefterGenerationRun savedRun = generationRunRepository.save(run);

        // ── Yevmiye XML (parçalı) ──
        EdefterXmlGenerator.Ctx ctx = xmlContext(company, period);
        List<EdefterXmlGenerator.XmlPart> journalParts =
                xmlGenerator.generateJournal(ctx, period, entries, maxRecords, maxBytes);
        outputValidator.assertBusinessRules(journalParts);

        List<EdefterArtifact> artifacts = new ArrayList<>();
        List<EdefterBerat> berats = new ArrayList<>();
        for (EdefterXmlGenerator.XmlPart part : journalParts) {
            String fname = fileName(period, "yevmiye", part.partNumber(), journalParts.size(), savedRun.getId(), "xml");
            outputValidator.assertWellFormed(fname, part.xml());
            outputValidator.assertOfficialSchema(fname, part.xml());
            outputValidator.assertOfficialRules(EdefterSchematron.Kind.YEVMIYE, EdefterSchematron.officialName(company.getTaxNumber(),
                    period.getPeriodYear(), period.getPeriodMonth(), "Y", journalParts.size() == 1 ? 0 : part.partNumber()), part.xml());
            EdefterArtifact xmlArt = storeArtifact(companyId, periodId, EdefterArtifactType.JOURNAL_XML,
                    EdefterBookType.JOURNAL, part.partNumber(), fname, part.xml(), savedRun.getId(), techVersion);
            artifacts.add(xmlArt);
            artifacts.add(makeBerat(company, period, xmlArt, part.xml(), entries, true, EdefterArtifactType.JOURNAL_BERAT, savedRun.getId(), berats));
        }

        // ── Defter-i Kebir XML ──
        EdefterXmlGenerator.XmlPart gl = xmlGenerator.generateGeneralLedger(ctx, period, entries);
        String glName = fileName(period, "kebir", 1, 1, savedRun.getId(), "xml");
        outputValidator.assertWellFormed(glName, gl.xml());
        outputValidator.assertOfficialSchema(glName, gl.xml());
        outputValidator.assertOfficialRules(EdefterSchematron.Kind.KEBIR, EdefterSchematron.officialName(company.getTaxNumber(),
                period.getPeriodYear(), period.getPeriodMonth(), "K", 0), gl.xml());
        EdefterArtifact glArt = storeArtifact(companyId, periodId, EdefterArtifactType.GENERAL_LEDGER_XML,
                EdefterBookType.GENERAL_LEDGER, 1, glName, gl.xml(), savedRun.getId(), techVersion);
        artifacts.add(glArt);
        artifacts.add(makeBerat(company, period, glArt, gl.xml(), entries, false, EdefterArtifactType.GENERAL_LEDGER_BERAT, savedRun.getId(), berats));

        // Defter Raporu (mizan): ay için tek dosya; imzasız (imza imzalama adımında eklenir)
        String drXml = raporGenerator.generate(ctx, period, entries);
        String drName = fileName(period, "defterraporu", 1, 1, savedRun.getId(), "xml");
        outputValidator.assertOfficialRules(EdefterSchematron.Kind.RAPOR, EdefterSchematron.officialName(company.getTaxNumber(),
                period.getPeriodYear(), period.getPeriodMonth(), "DR", 0), drXml);
        artifacts.add(storeArtifact(companyId, periodId, EdefterArtifactType.DEFTER_RAPORU, EdefterBookType.GENERAL_LEDGER, 1, drName,
                drXml, savedRun.getId(), techVersion));

        period.setGenerationRunId(savedRun.getId());
        period.setTechnicalRuleVersion(techVersion);
        period.setUpdatedAt(LocalDateTime.now());
        periodRepository.save(period);

        stateTransitionService.transition(period, EdefterState.GENERATED, userId,
                journalParts.size() + " yevmiye parçası + Defter-i Kebir üretildi (run " + savedRun.getId() + ")",
                jobId, correlationId);

        auditLogService.edefter(AuditSeverity.INFO, companyId, "EDEFTER_GENERATED",
                "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " XML/berat üretildi: "
                        + artifacts.size() + " artifact, " + berats.size() + " berat (run " + savedRun.getId() + ")",
                "EdefterPeriod", periodId, userId, "GENERATE", null, null, correlationId, jobId);

        return new GenerationResult(savedRun.getId(), journalParts.size(), artifacts.size(), berats.size(), journalContentHash);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Üretim bağlamı: mali yıl aralığı (dönemin mali yılı, yoksa takvim yılı), hesap adları ve kullanıcı adları. */
    private EdefterXmlGenerator.Ctx xmlContext(Company company, EdefterPeriod period) {
        java.time.LocalDate fyStart = java.time.LocalDate.of(period.getPeriodYear(), 1, 1);
        java.time.LocalDate fyEnd = java.time.LocalDate.of(period.getPeriodYear(), 12, 31);
        if (period.getFiscalYearId() != null) {
            var fy = fiscalYearRepository.findById(period.getFiscalYearId()).orElse(null);
            if (fy != null) {
                fyStart = fy.getStartDate();
                fyEnd = fy.getEndDate();
            }
        }
        Map<String, String> names = new java.util.HashMap<>();
        chartOfAccountRepository.findByCompanyId(period.getCompanyId()).forEach(a -> names.put(a.getAccountCode(), a.getAccountName()));
        Map<Long, String> users = new java.util.HashMap<>();
        return new EdefterXmlGenerator.Ctx(company, fyStart, fyEnd, names,
                id -> users.computeIfAbsent(id, k -> userRepository.findById(k).map(u -> u.getFullName() == null ? u.getUsername() : u.getFullName()).orElse(null)));
    }

    private EdefterArtifact storeArtifact(Long companyId, Long periodId, EdefterArtifactType type,
            EdefterBookType bookType, int part, String fileName, String xml, Long runId, String techVersion) {
        var stored = storage.writeText(companyId, periodId, fileName, xml);
        EdefterArtifact a = new EdefterArtifact();
        a.setCompanyId(companyId);
        a.setPeriodId(periodId);
        a.setArtifactType(type);
        a.setBookType(bookType);
        a.setPartNumber(part);
        a.setFileName(fileName);
        a.setStorageKey(stored.storageKey());
        a.setMimeType("application/xml");
        a.setFileSize(stored.size());
        a.setSha256Hash(stored.sha256());
        a.setGeneratorVersion(EdefterXmlGenerator.GENERATOR_VERSION);
        a.setTechnicalVersion(techVersion);
        a.setSchemaVersion(techVersion);
        a.setGenerationRunId(runId);
        a.setIsImmutable(true);
        return artifactRepository.save(a);
    }

    private EdefterArtifact makeBerat(Company company, EdefterPeriod period, EdefterArtifact sourceXml, String defterXml,
            List<JournalEntry> entries, boolean journal, EdefterArtifactType beratType, Long runId, List<EdefterBerat> collect) {
        String beratXml = beratGenerator.generateBerat(defterXml, sourceXml, entries, journal);
        outputValidator.assertOfficialRules(EdefterSchematron.Kind.BERAT, EdefterSchematron.officialName(company.getTaxNumber(),
                period.getPeriodYear(), period.getPeriodMonth(), journal ? "YB" : "KB", 0), beratXml);
        String beratName = sourceXml.getFileName().replace(".xml", "") + "-berat.xml";
        outputValidator.assertWellFormed(beratName, beratXml);
        EdefterArtifact beratArt = storeArtifact(period.getCompanyId(), period.getId(), beratType,
                sourceXml.getBookType(), sourceXml.getPartNumber(), beratName, beratXml, runId, sourceXml.getTechnicalVersion());

        EdefterBerat berat = new EdefterBerat();
        berat.setCompanyId(period.getCompanyId());
        berat.setPeriodId(period.getId());
        berat.setBookType(sourceXml.getBookType());
        berat.setPartNumber(sourceXml.getPartNumber());
        berat.setArtifactId(beratArt.getId());
        berat.setTaxpayerBeratHash(beratArt.getSha256Hash());
        berat.setStatus(EdefterBeratStatus.HASHED);
        // (company, period, book_type, part) unique - yeniden üretimde mevcut satırı güncelle
        beratRepository.findByPeriodId(period.getId()).stream()
                .filter(b -> b.getBookType() == berat.getBookType() && b.getPartNumber().equals(berat.getPartNumber()))
                .findFirst()
                .ifPresentOrElse(existing -> {
                    existing.setArtifactId(beratArt.getId());
                    existing.setTaxpayerBeratHash(beratArt.getSha256Hash());
                    existing.setStatus(EdefterBeratStatus.HASHED);
                    collect.add(beratRepository.save(existing));
                }, () -> collect.add(beratRepository.save(berat)));
        return beratArt;
    }

    private String fileName(EdefterPeriod p, String kind, int part, int totalParts, long runId, String ext) {
        String base = String.format("%d-%02d-%s-r%d", p.getPeriodYear(), p.getPeriodMonth(), kind, runId);
        return totalParts > 1 ? base + "-p" + part + "." + ext : base + "." + ext;
    }

    /** Zaman/UUID İÇERMEYEN, yalnızca muhasebe içeriğine bağlı deterministik hash (spec §38). */
    private String journalContentHash(List<JournalEntry> entries) {
        StringBuilder sb = new StringBuilder();
        for (JournalEntry e : entries) {
            sb.append(e.getEdefterJournalNumber()).append('|').append(e.getEntryDate()).append('|');
            e.getLines().stream()
                    .sorted(java.util.Comparator.comparing(l -> l.getEdefterLineNumber() == null ? 0L : l.getEdefterLineNumber()))
                    .forEach(l -> sb.append(l.getEdefterLineNumber()).append(':').append(l.getAccountCode()).append(':')
                            .append(nz(l.getDebit())).append(':').append(nz(l.getCredit())).append(';'));
            sb.append('\n');
        }
        return cryptoService.sha256Hex(sb.toString());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private String writeJson(Map<String, Object> m) {
        try {
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return "{}";
        }
    }
}
