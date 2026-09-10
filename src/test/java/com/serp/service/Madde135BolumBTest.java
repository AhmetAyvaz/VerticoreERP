package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.approval.ApprovalRule;
import com.serp.domain.purchase.PurchaseRequisitionStatus;
import com.serp.repository.ApprovalRuleRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.PurchaseRequisitionDto;
import java.math.BigDecimal;
import java.time.LocalDate;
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

    @Autowired WarehouseRepository warehouseRepository;

    @Test
    void purchaseRequisition_flow_nonFinancial_submitApprove() {
        // bkz. PROGRESS madde 157 - İç Talep MALİ VERİSİZ; tek adımlı onay.
        Long warehouseId = warehouseRepository.findByCompanyIdAndIsDeletedFalse(COMPANY).stream()
                .findFirst().orElseThrow().getId();

        PurchaseRequisitionDto dto = new PurchaseRequisitionDto();
        dto.setRequesterDept("BT");
        dto.setWarehouseId(warehouseId);
        dto.setNeededByDate(LocalDate.now().plusDays(7));
        dto.setPriority("ACIL");
        var line = new PurchaseRequisitionDto.Line();
        line.setDescription("Dizüstü bilgisayar");
        line.setQuantity(new BigDecimal("3"));
        line.setUnit("Adet");
        dto.getItems().add(line);

        PurchaseRequisitionDto saved = requisitionService.create(COMPANY, dto, 1L);
        assertThat(saved.getRequisitionNo()).isNotBlank();
        assertThat(saved.getStatus()).isEqualTo("DRAFT");
        assertThat(saved.getItems()).hasSize(1);

        PurchaseRequisitionDto submitted = requisitionService.submit(COMPANY, saved.getId());
        assertThat(submitted.getStatus()).isEqualTo("PENDING_APPROVAL");

        PurchaseRequisitionDto approved = requisitionService.approve(COMPANY, saved.getId());
        assertThat(approved.getStatus()).isEqualTo(PurchaseRequisitionStatus.APPROVED.name());
        assertThat(approved.getItems().get(0).getRemainingOrderQuantity()).isEqualByComparingTo("3");
    }
}
