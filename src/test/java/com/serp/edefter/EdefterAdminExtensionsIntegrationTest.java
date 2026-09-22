package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.edefter.EdefterNumberingEngine;
import com.serp.web.edefter.EdefterRuleVersionController;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. kullanıcı talebi ("mali müşavir gözüyle" e-Defter incelemesi sonrası onaylanan 7 maddelik
 * plan) - Madde 5 (kilitlemeden önce içerik önizlemesi, {@link EdefterNumberingEngine#preview})
 * ve Madde 6 ({@code edefter_rule_versions} admin ekranı/uç noktası,
 * {@link EdefterRuleVersionController}) için yeni testler.
 */
@SpringBootTest
@Transactional
class EdefterAdminExtensionsIntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterNumberingEngine numberingEngine;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired com.serp.service.edefter.EdefterPeriodService periodService;
    @Autowired EdefterRuleVersionController ruleVersionController;
    @Autowired UserRepository userRepository;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void authAsAdmin() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    private Long authAsNonPlatformAdminUser() {
        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("mdext-" + (seq++));
        u.setFullName("Test Kullanici");
        u.setRole(UserRole.ADMIN); // sirket-ici ADMIN ama PLATFORM admin degil (is_platform_admin=false)
        u.setPasswordHash("x");
        u.setIsActive(true);
        u.setIsPlatformAdmin(false);
        User saved = userRepository.saveAndFlush(u);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(saved.getId(), COMPANY, saved.getUsername(), UserRole.ADMIN, 0L), "x", List.of()));
        return saved.getId();
    }

    private List<EdefterPeriod> enable(int year) {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        return periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
    }

    private JournalEntry postedEntry(LocalDate date, String amount, LocalDateTime createdAt) {
        JournalEntry e = new JournalEntry();
        e.setCompanyId(COMPANY);
        e.setEntryNumber("MDEXT-" + (seq++));
        e.setEntryDate(date);
        e.setStatus(JournalStatus.POSTED);
        e.setCreatedAt(createdAt);
        JournalEntryLine d = new JournalEntryLine();
        d.setAccountCode("100.01");
        d.setDebit(new BigDecimal(amount));
        e.addLine(d);
        JournalEntryLine c = new JournalEntryLine();
        c.setAccountCode("600.01");
        c.setCredit(new BigDecimal(amount));
        e.addLine(c);
        return journalEntryRepository.saveAndFlush(e);
    }

    // ── Madde 5: önizleme ────────────────────────────────────────────────────

    @Test
    void preview_predictsNumbers_withoutPersistingOrLocking() {
        List<EdefterPeriod> periods = enable(2070);
        EdefterPeriod jan = periods.get(0);
        JournalEntry e1 = postedEntry(LocalDate.of(2070, 1, 5), "10", LocalDateTime.of(2070, 1, 5, 9, 0));
        JournalEntry e2 = postedEntry(LocalDate.of(2070, 1, 20), "30", LocalDateTime.of(2070, 1, 20, 9, 0));

        var preview = numberingEngine.preview(COMPANY, jan.getId());

        assertThat(preview.predictedStartNumber()).isEqualTo(1);
        assertThat(preview.predictedEndNumber()).isEqualTo(2);
        assertThat(preview.entries()).hasSize(2);
        assertThat(preview.entries().get(0).id()).isEqualTo(e1.getId());
        assertThat(preview.entries().get(0).predictedEdefterNumber()).isEqualTo(1);
        assertThat(preview.entries().get(1).id()).isEqualTo(e2.getId());
        assertThat(preview.entries().get(1).predictedEdefterNumber()).isEqualTo(2);
        assertThat(preview.entries().get(1).debitTotal()).isEqualByComparingTo("30");

        // ONEMLI: hicbir sey KALICI degil - donem hala DRAFT, fisler HALA numarasiz.
        EdefterPeriod reJan = periodRepository.findById(jan.getId()).orElseThrow();
        assertThat(reJan.getStatus()).isEqualTo(EdefterState.DRAFT);
        assertThat(journalEntryRepository.findById(e1.getId()).orElseThrow().getEdefterJournalNumber()).isNull();
    }

    @Test
    void preview_emptyPeriod_returnsEmptyPredictionNotError() {
        List<EdefterPeriod> periods = enable(2071);
        EdefterPeriod jan = periods.get(0);

        var preview = numberingEngine.preview(COMPANY, jan.getId());

        assertThat(preview.entries()).isEmpty();
        assertThat(preview.predictedEndNumber()).isEqualTo(preview.predictedStartNumber() - 1);
    }

    // ── Madde 6: edefter_rule_versions admin ekranı ─────────────────────────

    @Test
    void ruleVersion_companyScopedCreate_succeedsWithAdminPermission_andListsAlongsideGlobal() {
        authAsNonPlatformAdminUser(); // UserRole.ADMIN -> hasPermission("EDEFTER.ADMIN") = true (fail-open)
        var created = ruleVersionController.create(new EdefterRuleVersionController.CreateRuleVersionRequest(
                false, "TEST_RULE_" + seq, "v1", LocalDate.of(2026, 1, 1), null,
                "{\"value\":42}", "Test kaynak referansı"));

        assertThat(created.companyId()).isEqualTo(COMPANY);
        assertThat(created.isActive()).isTrue();

        var list = ruleVersionController.list();
        assertThat(list).anySatisfy(r -> assertThat(r.id()).isEqualTo(created.id()));
    }

    @Test
    void ruleVersion_globalCreate_requiresPlatformAdmin_rejectsOrdinaryCompanyAdmin() {
        authAsNonPlatformAdminUser();
        assertThatThrownBy(() -> ruleVersionController.create(new EdefterRuleVersionController.CreateRuleVersionRequest(
                true, "TEST_GLOBAL_RULE_" + seq, "v1", LocalDate.of(2026, 1, 1), null,
                "{\"value\":1}", "Test kaynak referansı")))
                .isInstanceOf(com.serp.service.ForbiddenOperationException.class);
    }

    @Test
    void ruleVersion_globalCreate_succeedsForPlatformAdmin_andIsCompanyIdNull() {
        authAsAdmin(); // gercek "admin" kullanicisi - V165'te is_platform_admin=true
        var created = ruleVersionController.create(new EdefterRuleVersionController.CreateRuleVersionRequest(
                true, "TEST_GLOBAL_RULE2_" + seq, "v1", LocalDate.of(2026, 1, 1), null,
                "{\"value\":2}", "Test kaynak referansı"));

        assertThat(created.companyId()).isNull();
    }

    @Test
    void ruleVersion_deactivate_marksInactive_doesNotDelete() {
        authAsAdmin();
        var created = ruleVersionController.create(new EdefterRuleVersionController.CreateRuleVersionRequest(
                false, "TEST_DEACT_RULE_" + seq, "v1", LocalDate.of(2026, 1, 1), null,
                "{\"value\":3}", "Test kaynak referansı"));

        var deactivated = ruleVersionController.deactivate(created.id());

        assertThat(deactivated.isActive()).isFalse();
        assertThat(deactivated.id()).isEqualTo(created.id());
        // hala listede (silinmedi, yalnizca pasif)
        var list = ruleVersionController.list();
        assertThat(list).anySatisfy(r -> {
            assertThat(r.id()).isEqualTo(created.id());
        });
    }

    @Test
    void ruleVersion_missingSourceReference_rejected() {
        authAsAdmin();
        assertThatThrownBy(() -> ruleVersionController.create(new EdefterRuleVersionController.CreateRuleVersionRequest(
                false, "TEST_NOSRC_" + seq, "v1", LocalDate.of(2026, 1, 1), null, "{\"value\":1}", "")))
                .isInstanceOf(com.serp.service.edefter.EdefterException.class);
    }
}
