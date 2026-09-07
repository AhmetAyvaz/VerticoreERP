package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.approval.ApprovalRule;
import com.serp.domain.purchase.PurchaseRequisition;
import com.serp.domain.purchase.PurchaseRequisitionItem;
import com.serp.domain.purchase.RfqQuote;
import com.serp.repository.ApprovalRuleRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 135 BÖLÜM B - iskonto zinciri, VKN, çok kademeli onay, satın alma talebi/RFQ. */
@SpringBootTest
@Transactional
class Madde135BolumBTest {

    private static final Long COMPANY = 1L;

    @Autowired ApprovalWorkflowService approvalWorkflowService;
    @Autowired ApprovalRuleRepository approvalRuleRepository;
    @Autowired PurchaseRequisitionService requisitionService;

    private long seq = System.nanoTime() % 100000;

    @Test
    void compoundDiscountChain_appliesFourStepsSequentially() {
        // 1000 × 0.90 × 0.95 × 0.98 × 0.99 = 829.521 → net 829.52
        var t = PricingCalculator.computeLine(new BigDecimal("10"), new BigDecimal("100"),
                new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("2"), new BigDecimal("1"),
                BigDecimal.ZERO, new BigDecimal("20"), BigDecimal.ONE);
        assertThat(t.net()).isEqualByComparingTo("829.52");
        assertThat(t.vat()).isEqualByComparingTo("165.90");
    }

    @Test
    void vknValidator_mod10_algorithm() {
        // GİB VKN algoritmasına göre "1234567890"un kontrol hanesi 0'dır → geçerli.
        assertThat(TcknValidator.isValidVkn("1234567890")).isTrue();
        assertThat(TcknValidator.isValidVkn("1234567891")).isFalse();   // kontrol hanesi 0 olmalı
        assertThat(TcknValidator.isValidVkn("123")).isFalse();
        assertThat(TcknValidator.isValidTcknOrVkn("1234567890")).isTrue();
        assertThat(TcknValidator.isValidTcknOrVkn("abc")).isFalse();
    }

    @Test
    void multiLevelApproval_blocksUntilAllStepsApproved() {
        ApprovalRule r1 = new ApprovalRule();
        r1.setCompanyId(COMPANY);
        r1.setDocType("SALES_ORDER");
        r1.setMinAmount(new BigDecimal("1000"));
        r1.setStepOrder(1);
        approvalRuleRepository.save(r1);
        ApprovalRule r2 = new ApprovalRule();
        r2.setCompanyId(COMPANY);
        r2.setDocType("SALES_ORDER");
        r2.setMinAmount(new BigDecimal("1000"));
        r2.setStepOrder(2);
        approvalRuleRepository.save(r2);

        long docId = 900000L + (seq++);
        var steps = approvalWorkflowService.ensureSteps(COMPANY, "SALES_ORDER", docId, new BigDecimal("5000"));
        assertThat(steps).hasSize(2);
        assertThat(approvalWorkflowService.isFullyApproved(COMPANY, "SALES_ORDER", docId)).isFalse();

        approvalWorkflowService.act(COMPANY, steps.get(0).getId(), 1L, true, "ok");
        assertThat(approvalWorkflowService.isFullyApproved(COMPANY, "SALES_ORDER", docId)).isFalse();
        approvalWorkflowService.act(COMPANY, steps.get(1).getId(), 1L, true, "ok");
        assertThat(approvalWorkflowService.isFullyApproved(COMPANY, "SALES_ORDER", docId)).isTrue();

        // düşük tutarlı belge için kural aralık dışı → adım yok → doğrudan onaylı
        long low = 900000L + (seq++);
        approvalWorkflowService.ensureSteps(COMPANY, "SALES_ORDER", low, new BigDecimal("10"));
        assertThat(approvalWorkflowService.isFullyApproved(COMPANY, "SALES_ORDER", low)).isTrue();
    }

    /** bkz. test.md CON-07 - onay adımı iki kez sonuçlandırılamaz; @Version optimistic lock
     * eşzamanlı çift-vermede ikinci commit'i reddeder (burada sıralı tekrar denenir). */
    @Test
    void approvalStep_cannotBeActedTwice() {
        ApprovalRule r = new ApprovalRule();
        r.setCompanyId(COMPANY);
        r.setDocType("SALES_ORDER");
        r.setMinAmount(new BigDecimal("1000"));
        r.setStepOrder(1);
        approvalRuleRepository.save(r);

        long docId = 910000L + (seq++);
        var steps = approvalWorkflowService.ensureSteps(COMPANY, "SALES_ORDER", docId, new BigDecimal("5000"));
        Long stepId = steps.get(0).getId();

        approvalWorkflowService.act(COMPANY, stepId, 1L, true, "ilk onay");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> approvalWorkflowService.act(COMPANY, stepId, 2L, false, "ikinci kez"))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void purchaseRequisition_flow_estimateAndQuoteSelection() {
        PurchaseRequisition r = new PurchaseRequisition();
        r.setRequesterDept("BT");
        PurchaseRequisitionItem it = new PurchaseRequisitionItem();
        it.setDescription("Dizüstü bilgisayar");
        it.setQuantity(new BigDecimal("3"));
        it.setEstimatedUnitPrice(new BigDecimal("25000"));
        PurchaseRequisition saved = requisitionService.create(COMPANY, r, List.of(it), 1L);
        assertThat(saved.getTotalEstimate()).isEqualByComparingTo("75000.00");
        assertThat(saved.getRequisitionNo()).isNotBlank();

        RfqQuote q1 = new RfqQuote();
        q1.setRequisitionId(saved.getId());
        q1.setSupplierId(1L);
        q1.setTotalAmount(new BigDecimal("74000"));
        requisitionService.addQuote(COMPANY, q1);
        RfqQuote q2 = new RfqQuote();
        q2.setRequisitionId(saved.getId());
        q2.setSupplierId(2L);
        q2.setTotalAmount(new BigDecimal("71000"));
        RfqQuote q2s = requisitionService.addQuote(COMPANY, q2);

        var quotes = requisitionService.quotes(COMPANY, saved.getId());
        assertThat(quotes.get(0).getTotalAmount()).isEqualByComparingTo("71000"); // en düşük başta

        requisitionService.selectQuote(COMPANY, q2s.getId());
        assertThat(requisitionService.quotes(COMPANY, saved.getId()).stream()
                .filter(q -> Boolean.TRUE.equals(q.getIsSelected())).count()).isEqualTo(1);
    }
}
