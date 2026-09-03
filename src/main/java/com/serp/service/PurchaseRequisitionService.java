package com.serp.service;

import com.serp.domain.purchase.PurchaseRequisition;
import com.serp.domain.purchase.PurchaseRequisitionItem;
import com.serp.domain.purchase.RfqQuote;
import com.serp.repository.PurchaseRequisitionItemRepository;
import com.serp.repository.PurchaseRequisitionRepository;
import com.serp.repository.RfqQuoteRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 ([TC-SAT-051]) - Satın Alma Talebi → onay → RFQ (teklif toplama) →
 * kıyaslama → seçim. Onaylanmış talep ve seçilen teklif Satın Alma Siparişi'ne dönüştürülmeye
 * hazırdır (PO oluşturma mevcut PurchaseOrder akışıyla yapılır).
 */
@Service
public class PurchaseRequisitionService {

    private final PurchaseRequisitionRepository requisitionRepository;
    private final PurchaseRequisitionItemRepository itemRepository;
    private final RfqQuoteRepository quoteRepository;
    private final ApprovalWorkflowService approvalWorkflowService;
    private final DocumentNumberGenerator documentNumberGenerator;

    public PurchaseRequisitionService(PurchaseRequisitionRepository requisitionRepository,
            PurchaseRequisitionItemRepository itemRepository, RfqQuoteRepository quoteRepository,
            ApprovalWorkflowService approvalWorkflowService, DocumentNumberGenerator documentNumberGenerator) {
        this.requisitionRepository = requisitionRepository;
        this.itemRepository = itemRepository;
        this.quoteRepository = quoteRepository;
        this.approvalWorkflowService = approvalWorkflowService;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    public List<PurchaseRequisition> list(Long companyId) {
        return requisitionRepository.findByCompanyIdOrderByRequestDateDescIdDesc(companyId);
    }

    public List<PurchaseRequisitionItem> itemsOf(Long requisitionId) {
        return itemRepository.findByRequisitionId(requisitionId);
    }

    @Transactional
    public PurchaseRequisition create(Long companyId, PurchaseRequisition r, List<PurchaseRequisitionItem> items, Long userId) {
        r.setCompanyId(companyId);
        r.setCreatedBy(userId);
        r.setRequesterUserId(userId);
        if (r.getRequestDate() == null) {
            r.setRequestDate(LocalDate.now());
        }
        if (r.getRequisitionNo() == null || r.getRequisitionNo().isBlank()) {
            r.setRequisitionNo("STL-" + documentNumberGenerator.generate(companyId,
                    com.serp.domain.parameter.NumeratorObjectType.PAYMENT, "ACCT_JOURNAL_NUMBERING_FORMAT", "STL", "ACCT_JOURNAL"));
        }
        r.setStatus("DRAFT");
        BigDecimal est = BigDecimal.ZERO;
        for (PurchaseRequisitionItem it : items) {
            est = est.add(nz(it.getQuantity()).multiply(nz(it.getEstimatedUnitPrice())));
        }
        r.setTotalEstimate(est.setScale(2, java.math.RoundingMode.HALF_UP));
        PurchaseRequisition saved = requisitionRepository.save(r);
        for (PurchaseRequisitionItem it : items) {
            it.setRequisitionId(saved.getId());
            itemRepository.save(it);
        }
        return saved;
    }

    @Transactional
    public PurchaseRequisition submit(Long companyId, Long id) {
        PurchaseRequisition r = load(companyId, id);
        if (!"DRAFT".equals(r.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca TASLAK talep onaya gönderilebilir");
        }
        r.setStatus("PENDING");
        approvalWorkflowService.ensureSteps(companyId, "PURCHASE_REQUISITION", id, r.getTotalEstimate());
        return requisitionRepository.save(r);
    }

    @Transactional
    public PurchaseRequisition setStatus(Long companyId, Long id, String status) {
        PurchaseRequisition r = load(companyId, id);
        if ("APPROVED".equals(status) && !approvalWorkflowService.isFullyApproved(companyId, "PURCHASE_REQUISITION", id)) {
            throw new BusinessRuleViolationException("Çok kademeli onay tamamlanmadan talep onaylanamaz");
        }
        r.setStatus(status);
        return requisitionRepository.save(r);
    }

    @Transactional
    public RfqQuote addQuote(Long companyId, RfqQuote q) {
        q.setCompanyId(companyId);
        if (q.getQuoteDate() == null) {
            q.setQuoteDate(LocalDate.now());
        }
        load(companyId, q.getRequisitionId());
        RfqQuote saved = quoteRepository.save(q);
        requisitionRepository.findById(q.getRequisitionId()).ifPresent(r -> {
            if ("APPROVED".equals(r.getStatus())) {
                r.setStatus("RFQ_SENT");
                requisitionRepository.save(r);
            }
        });
        return saved;
    }

    public List<RfqQuote> quotes(Long companyId, Long requisitionId) {
        return quoteRepository.findByCompanyIdAndRequisitionIdOrderByTotalAmountAsc(companyId, requisitionId);
    }

    @Transactional
    public RfqQuote selectQuote(Long companyId, Long quoteId) {
        RfqQuote q = quoteRepository.findById(quoteId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Teklif bulunamadı"));
        for (RfqQuote other : quoteRepository.findByCompanyIdAndRequisitionIdOrderByTotalAmountAsc(companyId, q.getRequisitionId())) {
            other.setIsSelected(other.getId().equals(quoteId));
            quoteRepository.save(other);
        }
        return q;
    }

    private PurchaseRequisition load(Long companyId, Long id) {
        return requisitionRepository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Satın alma talebi bulunamadı: id=" + id));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
