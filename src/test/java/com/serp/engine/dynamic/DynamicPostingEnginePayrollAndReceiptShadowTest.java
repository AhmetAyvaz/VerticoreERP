package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 241 FAZ 1 - Bordro (HR_PAYROLL_POSTED) + e-Müstahsil/e-SMM Makbuzu
 * (PROFESSIONAL_RECEIPT_*) aileleri. Bu 5 olay hâlâ CANLI `PostingRuleEngine` üzerinden çalışıyor
 * - normal gölge karşılaştırma ile kanıtlanır.
 */
@SpringBootTest
@Transactional
class DynamicPostingEnginePayrollAndReceiptShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;
    @Autowired com.serp.service.AccountRoleService accountRoleService;
    @Autowired com.serp.repository.ChartOfAccountRepository chartOfAccountRepository;

    @Test
    void hrPayrollPosted_matchesOldEngine() {
        // bkz. Toplu Maaş Tahakkuk Fişi: BORÇ 770.01=NET_TOTAL(employerCost) / ALACAK
        // 335.01+361.01+360.01 = GRAND_TOTAL(netPayable)+VAT_TOTAL(sgkEmployer)+COST_TOTAL
        // (incomeTaxWithholding) - denge için employerCost = netPayable+sgkEmployer+incomeTax.
        PostingContext.PayrollPostingRequest request = new PostingContext.PayrollPostingRequest(
                COMPANY, PostingEventType.HR_PAYROLL_POSTED, 1L,
                new BigDecimal("50000.00"), new BigDecimal("10250.00"),
                new BigDecimal("33750.00"), new BigDecimal("6000.00"),
                LocalDate.now(), 1L, "Gölge Karşılaştırma - Bordro");
        assertShadowMatch(PostingContext.ofPayroll(request));
    }

    @Test
    void professionalReceiptMustahsilPosted_matchesOldEngine() {
        PostingContext.ProfessionalReceiptPostingRequest request = new PostingContext.ProfessionalReceiptPostingRequest(
                COMPANY, PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED, 1L,
                new BigDecimal("2000.00"), BigDecimal.ZERO,
                new BigDecimal("40.00"), new BigDecimal("1960.00"),
                "100.01", LocalDate.now(), 1L, "Gölge Karşılaştırma - e-Müstahsil Onayı");
        assertShadowMatch(PostingContext.ofProfessionalReceipt(request));
    }

    @Test
    void professionalReceiptMustahsilCancelled_matchesOldEngine() {
        PostingContext.ProfessionalReceiptPostingRequest request = new PostingContext.ProfessionalReceiptPostingRequest(
                COMPANY, PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED, 1L,
                new BigDecimal("2000.00"), BigDecimal.ZERO,
                new BigDecimal("40.00"), new BigDecimal("1960.00"),
                "100.01", LocalDate.now(), 1L, "Gölge Karşılaştırma - e-Müstahsil İptal");
        assertShadowMatch(PostingContext.ofProfessionalReceipt(request));
    }

    @Test
    void professionalReceiptSmmPosted_matchesOldEngine() {
        PostingContext.ProfessionalReceiptPostingRequest request = new PostingContext.ProfessionalReceiptPostingRequest(
                COMPANY, PostingEventType.PROFESSIONAL_RECEIPT_SMM_POSTED, 1L,
                new BigDecimal("5000.00"), new BigDecimal("1000.00"),
                new BigDecimal("1000.00"), new BigDecimal("5000.00"),
                "100.01", LocalDate.now(), 1L, "Gölge Karşılaştırma - e-SMM Onayı");
        alignSmmVatRoleWithLegacyRule();
        assertShadowMatch(PostingContext.ofProfessionalReceipt(request));
    }

    @Test
    void professionalReceiptSmmCancelled_matchesOldEngine() {
        PostingContext.ProfessionalReceiptPostingRequest request = new PostingContext.ProfessionalReceiptPostingRequest(
                COMPANY, PostingEventType.PROFESSIONAL_RECEIPT_SMM_CANCELLED, 1L,
                new BigDecimal("5000.00"), new BigDecimal("1000.00"),
                new BigDecimal("1000.00"), new BigDecimal("5000.00"),
                "100.01", LocalDate.now(), 1L, "Gölge Karşılaştırma - e-SMM İptal");
        alignSmmVatRoleWithLegacyRule();
        assertShadowMatch(PostingContext.ofProfessionalReceipt(request));
    }

    /** Eski motorun kural tablosu e-SMM KDV'sini sabit 191.20'ye yazar; yeni motor rolü okur (V236 sonrası
     * şirket 1'de 191.01) - karşılaştırma için rol eski kuralın hesabına bağlanır. */
    private void alignSmmVatRoleWithLegacyRule() {
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY, "191.20").isEmpty()) {
            com.serp.domain.accounting.ChartOfAccount a = new com.serp.domain.accounting.ChartOfAccount();
            a.setCompanyId(COMPANY);
            a.setAccountCode("191.20");
            a.setAccountName("İndirilecek KDV %20 (gölge test)");
            a.setAccountLevel(com.serp.domain.accounting.AccountLevel.ALT_HESAP);
            a.setIsSelectable(true);
            chartOfAccountRepository.save(a);
        }
        accountRoleService.assign(COMPANY, "SMM_INPUT_VAT", "191.20", 1L);
    }

    private void assertShadowMatch(PostingContext ctx) {
        Optional<ResolvedPosting> oldResult = postingRuleEngine.resolve(ctx);
        Optional<ResolvedPosting> newResult = dynamicPostingEngine.resolve(ctx);
        assertThat(oldResult).as("eski motor bir sonuç üretmeli").isPresent();
        assertThat(newResult).as("yeni motor bir sonuç üretmeli").isPresent();
        assertThat(grouped(newResult.get().lines()))
                .as("yeni motor eski motorla BİREBİR aynı üretmeli")
                .isEqualTo(grouped(oldResult.get().lines()));
    }

    private Map<String, BigDecimal> grouped(List<ResolvedPostingLine> lines) {
        Map<String, BigDecimal> map = new TreeMap<>();
        for (ResolvedPostingLine l : lines) {
            if (l.amount() == null || l.amount().signum() == 0) {
                continue;
            }
            map.merge(l.accountCode() + "/" + l.side(), l.amount(), BigDecimal::add);
        }
        return map;
    }
}
