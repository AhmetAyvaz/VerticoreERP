package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.service.FinanceJournalPostingService.Line;
import com.serp.web.dto.CompanyProfileDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. ISLETME_KURULUM_BULGULARI.md - Logo/Netsis/Uyumsoft araştırması: ŞAHIS firması artan
 * oranlı Gelir Vergisi'ne tabidir, {@link FiscalYearClosingService} bu şirketler için SABİT
 * Kurumlar Vergisi karşılığı (370) AYIRMAMALI - bkz. {@link FiscalYearTaxProvisionTest} (LIMITED yolu). */
@SpringBootTest
@Transactional
class FiscalYearSahisNoTaxProvisionTest {

    @Autowired CompanyProvisioningService companyProvisioningService;
    @Autowired FiscalYearService fiscalYearService;
    @Autowired FiscalYearClosingService fiscalYearClosingService;
    @Autowired FinanceJournalPostingService financeJournalPostingService;
    @Autowired com.serp.repository.CompanyRepository companyRepository;

    @Test
    void sahisFirmasi_closingBooksFullProfitToEquity_withoutTaxProvision() {
        Long systemReferenceId = companyRepository.findByIsSystemReferenceTrue().orElseThrow().getId();
        CompanyProfileDto profile = new CompanyProfileDto();
        profile.setName("Şahıs Test İşletmesi " + System.nanoTime());
        profile.setLegalType("SAHIS");
        var result = companyProvisioningService.createCompany(systemReferenceId, profile, "Test Yönetici", "sahistest_" + System.nanoTime());
        Long companyId = result.company().getId();
        assertThat(companyRepository.findById(companyId).orElseThrow().getLegalType()).isEqualTo("SAHIS");

        // Bu şirketin varsayılan Mali Yılı (seedCurrentFiscalYear) zaten OPEN - ayrıca yenisi açılmaz.
        var fy = fiscalYearService.list(companyId).get(0);
        LocalDate postingDate = fy.getStartDate().plusMonths(1);
        financeJournalPostingService.post(companyId, postingDate, PostingEventType.CHECK_NOTE_ACCEPTED, 990201L, "test gelir", 1L,
                List.of(Line.debit("120.01", new BigDecimal("1000")), Line.credit("600.01", new BigDecimal("1000"))));

        var closing = fiscalYearClosingService.closeWithEntry(fy.getId(), companyId, 1L);
        JournalEntry entry = closing.closingEntry();

        assertThat(entry.getLines()).noneMatch(l -> "370.01".equals(l.getAccountCode()));
        assertThat(entry.getLines()).anyMatch(l -> "590.01".equals(l.getAccountCode())
                && l.getCredit() != null && l.getCredit().compareTo(closing.netResult()) == 0);
    }
}
