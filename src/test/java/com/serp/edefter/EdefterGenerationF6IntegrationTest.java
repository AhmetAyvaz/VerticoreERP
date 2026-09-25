package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.edefter.EdefterRuleVersion;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterGenerationRunRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterRuleVersionRepository;
import com.serp.service.edefter.EdefterGenerationRunner;
import com.serp.service.edefter.EdefterGenerationService;
import com.serp.service.edefter.EdefterNumberingEngine;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterStateTransitionService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 6 - XML/berat üretimi (spec §18-23, §37-38, §68-71).
 *
 * <p>KAPSAM: LOCKED → GENERATING → GENERATED; Yevmiye + Defter-i Kebir XML + berat artifact'ları
 * (hash/boyut/generator sürümü); generation_run + input snapshot (reproducibility zinciri);
 * XML iyi biçimli + dengeli toplam; parametrik bölme (MAX_RECORD_COUNT); yeniden üretim →
 * YENİ run ama AYNI içerik hash'i (determinizm spec §38).
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = "edefter.storage.root=target/edefter-test-storage")
class EdefterGenerationF6IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterGenerationService generationService;
    @Autowired EdefterGenerationRunner generationRunner;
    @Autowired EdefterNumberingEngine numberingEngine;
    @Autowired EdefterPeriodService periodService;
    @Autowired EdefterStateTransitionService stateTransitionService;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired EdefterArtifactRepository artifactRepository;
    @Autowired EdefterGenerationRunRepository generationRunRepository;
    @Autowired EdefterBeratRepository beratRepository;
    @Autowired EdefterRuleVersionRepository ruleVersionRepository;
    @Autowired com.serp.service.edefter.EdefterArtifactStorage artifactStorage;

    private long seq = System.nanoTime() % 100000;

    private EdefterPeriod lockedPeriodWithEntries(int year, int entryCount) {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        EdefterPeriod jan = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        jan.setStatus(EdefterState.PRECHECK_PASSED);
        periodRepository.saveAndFlush(jan);

        for (int i = 0; i < entryCount; i++) {
            JournalEntry e = new JournalEntry();
            e.setCompanyId(COMPANY);
            e.setEntryNumber("F6-" + (seq++));
            e.setEntryDate(LocalDate.of(year, 1, 5 + i));
            e.setStatus(JournalStatus.POSTED);
            e.setCreatedAt(LocalDateTime.of(year, 1, 5 + i, 9, 0));
            JournalEntryLine d = new JournalEntryLine();
            d.setAccountCode("100.01");
            d.setDebit(new BigDecimal("100.00"));
            e.addLine(d);
            JournalEntryLine c = new JournalEntryLine();
            c.setAccountCode("600.01");
            c.setCredit(new BigDecimal("100.00"));
            e.addLine(c);
            journalEntryRepository.saveAndFlush(e);
        }
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "num-" + (seq++), "c-" + (seq++));
        return periodRepository.findById(jan.getId()).orElseThrow();
    }

    private void toGenerating(EdefterPeriod p) {
        stateTransitionService.transition(p, EdefterState.GENERATING, 1L, "test", null, null);
    }

    // ═══════════════════════════════════════════════════════════════════════

    @Autowired com.serp.repository.CompanyRepository companyRepositoryForProfile;

    @org.junit.jupiter.api.BeforeEach
    void completeEdefterProfile() {
        EdefterTestProfile.complete(companyRepositoryForProfile);
    }

    @Test
    void generate_producesJournalAndLedgerXmlAndBerats_thenGenerated() {
        EdefterPeriod p = lockedPeriodWithEntries(2070, 3);
        toGenerating(p);

        var r = generationService.generate(COMPANY, p.getId(), 1L, "gen-job", "gen-corr");

        assertThat(r.journalParts()).isEqualTo(1);
        assertThat(r.berats()).isEqualTo(2); // journal + general ledger
        assertThat(r.journalContentHash()).hasSize(64);

        List<com.serp.domain.edefter.EdefterArtifact> arts = artifactRepository.findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(p.getId());
        assertThat(arts).extracting(a -> a.getArtifactType().name())
                .contains("JOURNAL_XML", "JOURNAL_BERAT", "GENERAL_LEDGER_XML", "GENERAL_LEDGER_BERAT");
        assertThat(arts).allSatisfy(a -> {
            assertThat(a.getSha256Hash()).hasSize(64);
            assertThat(a.getFileSize()).isPositive();
            assertThat(a.getGeneratorVersion()).isEqualTo(com.serp.service.edefter.EdefterXmlGenerator.GENERATOR_VERSION);
            assertThat(a.getIsImmutable()).isTrue();
        });

        assertThat(beratRepository.findByPeriodId(p.getId()))
                .hasSize(2)
                .allSatisfy(b -> {
                    assertThat(b.getStatus()).isEqualTo(EdefterBeratStatus.HASHED);
                    assertThat(b.getTaxpayerBeratHash()).hasSize(64);
                });

        var run = generationRunRepository.findByPeriodIdOrderByIdDesc(p.getId()).get(0);
        assertThat(run.getInputSnapshotJson()).contains("journalNumbers").contains("contentHash");

        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.GENERATED);
    }

    @Test
    void generatedJournalXml_isWellFormed_andBalanced() throws Exception {
        EdefterPeriod p = lockedPeriodWithEntries(2071, 2);
        toGenerating(p);
        generationService.generate(COMPANY, p.getId(), 1L, "j", "c");

        var journalXml = artifactRepository.findByPeriodIdAndArtifactType(p.getId(), EdefterArtifactType.JOURNAL_XML).get(0);
        String xml = new String(artifactStorage.readBytes(journalXml.getStorageKey()), java.nio.charset.StandardCharsets.UTF_8);

        assertThat(xml).contains("<edefter:defter").contains(">000001<").contains(">000002<"); // GİB XBRL-GL yevmiye madde numaraları
        assertThat(xml).contains("<gl-bus:totalDebit").contains("<gl-bus:totalCredit");
        // well-formed parse
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    void splitting_respectsMaxRecordCountRule() {
        // şirkete özel MAX_RECORD_COUNT = 2 (satır); 3 fiş × 2 satır = 6 satır → 3 parça
        EdefterRuleVersion rule = new EdefterRuleVersion();
        rule.setCompanyId(COMPANY);
        rule.setRuleCode("MAX_RECORD_COUNT");
        rule.setVersion("test-" + (seq++));
        rule.setEffectiveFrom(LocalDate.of(2000, 1, 1));
        rule.setValueJson("{\"value\": 2}");
        rule.setSourceReference("TEST");
        rule.setIsActive(true);
        ruleVersionRepository.saveAndFlush(rule);

        EdefterPeriod p = lockedPeriodWithEntries(2072, 3);
        toGenerating(p);
        var r = generationService.generate(COMPANY, p.getId(), 1L, "j", "c");

        assertThat(r.journalParts()).isEqualTo(3);
        var parts = artifactRepository.findByPeriodIdAndArtifactType(p.getId(), EdefterArtifactType.JOURNAL_XML);
        assertThat(parts).extracting(a -> a.getPartNumber()).containsExactlyInAnyOrder(1, 2, 3);
    }

    @Test
    void regenerate_afterGenerated_newRun_sameContentHash_sameXmlHash() {
        EdefterPeriod p = lockedPeriodWithEntries(2073, 3);
        toGenerating(p);
        var r1 = generationService.generate(COMPANY, p.getId(), 1L, "j1", "c1");
        String xmlHash1 = artifactRepository.findByPeriodIdAndArtifactType(p.getId(), EdefterArtifactType.JOURNAL_XML)
                .get(0).getSha256Hash();

        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow(); // GENERATED
        stateTransitionService.transition(re, EdefterState.GENERATING, 1L, "regen", null, null);
        var r2 = generationService.generate(COMPANY, p.getId(), 1L, "j2", "c2");

        assertThat(r2.runId()).isNotEqualTo(r1.runId());
        assertThat(r2.journalContentHash()).isEqualTo(r1.journalContentHash()); // determinizm (spec §38)
        String xmlHash2 = artifactRepository.findByPeriodIdAndArtifactType(p.getId(), EdefterArtifactType.JOURNAL_XML)
                .stream().max(java.util.Comparator.comparing(com.serp.domain.edefter.EdefterArtifact::getId))
                .orElseThrow().getSha256Hash();
        assertThat(xmlHash2).isEqualTo(xmlHash1); // aynı içerik → aynı hash
    }

    @Test
    void runner_LOCKED_toGENERATED() {
        EdefterPeriod p = lockedPeriodWithEntries(2074, 2);
        EdefterJob job = new EdefterJob();
        job.setJobId(UUID.randomUUID().toString());
        job.setCompanyId(COMPANY);
        job.setPeriodId(p.getId());
        job.setOperation(EdefterJobOperation.EDEFTER_GENERATION);
        job.setIdempotencyKey("k-" + (seq++));
        job.setCorrelationId("c-" + (seq++));
        job.setCreatedBy(1L);

        String summary = generationRunner.run(job, Map.of());
        assertThat(summary).contains("journalParts=1").contains("artifacts=");
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.GENERATED);
    }

    @Test
    void reproducibilityChain_artifactToRunToSnapshotToEntries() {
        EdefterPeriod p = lockedPeriodWithEntries(2075, 2);
        toGenerating(p);
        generationService.generate(COMPANY, p.getId(), 1L, "j", "c");

        var artifact = artifactRepository.findByPeriodIdAndArtifactType(p.getId(), EdefterArtifactType.JOURNAL_XML).get(0);
        var run = generationRunRepository.findById(artifact.getGenerationRunId()).orElseThrow();
        assertThat(run.getPeriodId()).isEqualTo(p.getId());
        assertThat(run.getGeneratorVersion()).isEqualTo(com.serp.service.edefter.EdefterXmlGenerator.GENERATOR_VERSION);

        List<JournalEntry> entries = journalEntryRepository.findByEdefterPeriodIdOrderByEdefterJournalNumberAsc(p.getId());
        for (JournalEntry e : entries) {
            assertThat(run.getInputSnapshotJson()).contains(String.valueOf(e.getId()));
        }
    }
}
