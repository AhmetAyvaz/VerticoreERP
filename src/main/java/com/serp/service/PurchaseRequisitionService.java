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
    private final PurchaseOfferService purchaseOfferService;
    private final PurchaseOfferToOrderService purchaseOfferToOrderService;
    private final com.serp.repository.SupplierRepository supplierRepository;
    private final com.serp.repository.ProductRepository productRepository;
    private final com.serp.repository.PurchaseOrderRepository purchaseOrderRepository;

    public PurchaseRequisitionService(PurchaseRequisitionRepository requisitionRepository,
            PurchaseRequisitionItemRepository itemRepository, RfqQuoteRepository quoteRepository,
            ApprovalWorkflowService approvalWorkflowService, DocumentNumberGenerator documentNumberGenerator,
            PurchaseOfferService purchaseOfferService, PurchaseOfferToOrderService purchaseOfferToOrderService,
            com.serp.repository.SupplierRepository supplierRepository,
            com.serp.repository.ProductRepository productRepository,
            com.serp.repository.PurchaseOrderRepository purchaseOrderRepository) {
        this.requisitionRepository = requisitionRepository;
        this.itemRepository = itemRepository;
        this.quoteRepository = quoteRepository;
        this.approvalWorkflowService = approvalWorkflowService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.purchaseOfferService = purchaseOfferService;
        this.purchaseOfferToOrderService = purchaseOfferToOrderService;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
    }

    // ═══ bkz. PROGRESS madde 136 MODÜL 3 - RFQ akışı + kıyaslama matrisi + seç-ve-sipariş ═══

    @Transactional
    public List<com.serp.domain.order.PurchaseOffer> sendRfq(Long companyId, Long requisitionId,
            List<Long> supplierIds, Long userId) {
        PurchaseRequisition r = load(companyId, requisitionId);
        if ("DRAFT".equals(r.getStatus()) || "PENDING".equals(r.getStatus())) {
            throw new BusinessRuleViolationException("RFQ göndermeden önce talebin onaylanması gerekir.");
        }
        return purchaseOfferService.createFromRequisition(companyId, userId, requisitionId, supplierIds);
    }

    public com.serp.web.dto.PurchaseComparisonMatrixDto comparison(Long companyId, Long requisitionId) {
        PurchaseRequisition r = load(companyId, requisitionId);
        List<PurchaseRequisitionItem> reqItems = itemRepository.findByRequisitionId(requisitionId).stream()
                .filter(it -> it.getProductId() != null).toList();
        java.util.Map<Long, String> productNames = new java.util.HashMap<>();
        productRepository.findByCompanyIdAndIsDeletedFalse(companyId)
                .forEach(p -> productNames.put(p.getId(), p.getProductName()));
        java.util.Map<Long, String> supplierNames = new java.util.HashMap<>();
        java.util.Map<Long, String> supplierCodes = new java.util.HashMap<>();
        supplierRepository.findByCompanyIdAndIsDeletedFalse(companyId).forEach(s -> {
            supplierNames.put(s.getId(), s.getCompanyName());
            supplierCodes.put(s.getId(), s.getSupplierCode());
        });

        List<com.serp.web.dto.PurchaseComparisonMatrixDto.ItemRow> rows = reqItems.stream()
                .map(it -> new com.serp.web.dto.PurchaseComparisonMatrixDto.ItemRow(
                        "P" + it.getProductId(),
                        productNames.getOrDefault(it.getProductId(), it.getDescription() != null ? it.getDescription() : "Ürün #" + it.getProductId()),
                        it.getUnit(), it.getQuantity()))
                .toList();

        List<com.serp.domain.order.PurchaseOffer> offers = purchaseOfferService.listByRequisition(companyId, requisitionId);
        java.math.BigDecimal minTotal = offers.stream()
                .map(com.serp.domain.order.PurchaseOffer::getGrandTotal)
                .filter(java.util.Objects::nonNull)
                .min(java.util.Comparator.naturalOrder()).orElse(null);
        Integer minDelivery = offers.stream()
                .map(com.serp.domain.order.PurchaseOffer::getDeliveryDays)
                .filter(java.util.Objects::nonNull)
                .min(java.util.Comparator.naturalOrder()).orElse(null);

        List<com.serp.web.dto.PurchaseComparisonMatrixDto.OfferColumn> cols = new java.util.ArrayList<>();
        for (com.serp.domain.order.PurchaseOffer o : offers) {
            java.util.Map<String, com.serp.web.dto.PurchaseComparisonMatrixDto.LineCell> lines = new java.util.HashMap<>();
            for (com.serp.domain.order.PurchaseOfferItem oi : o.getItems()) {
                lines.put("P" + oi.getProductId(),
                        new com.serp.web.dto.PurchaseComparisonMatrixDto.LineCell(oi.getUnitPrice(), oi.getLineTotal()));
            }
            boolean lowest = minTotal != null && o.getGrandTotal() != null && o.getGrandTotal().compareTo(minTotal) == 0;
            boolean fastest = minDelivery != null && minDelivery.equals(o.getDeliveryDays());
            String eval = "EXPENSIVE";
            if (minTotal != null && minTotal.signum() > 0 && o.getGrandTotal() != null) {
                double ratio = o.getGrandTotal().doubleValue() / minTotal.doubleValue();
                eval = ratio <= 1.05 ? "CHEAP" : ratio <= 1.20 ? "BALANCED" : "EXPENSIVE";
            }
            String orderNo = o.getConvertedOrderId() == null ? null
                    : purchaseOrderRepository.findById(o.getConvertedOrderId()).map(com.serp.domain.order.PurchaseOrder::getOrderNumber).orElse(null);
            cols.add(new com.serp.web.dto.PurchaseComparisonMatrixDto.OfferColumn(
                    o.getId(), o.getOfferNumber(), o.getSupplierId(),
                    supplierNames.getOrDefault(o.getSupplierId(), "Tedarikçi #" + o.getSupplierId()),
                    supplierCodes.get(o.getSupplierId()), o.getCurrency(), o.getPaymentType(), o.getDeliveryDays(),
                    o.getGrandTotal(), o.getStatus().name(), o.getConvertedOrderId(), orderNo,
                    lowest, fastest, eval, lines));
        }
        return new com.serp.web.dto.PurchaseComparisonMatrixDto(requisitionId, r.getRequisitionNo(), rows, cols);
    }

    @Transactional
    public com.serp.domain.order.PurchaseOrder selectAndOrder(Long companyId, Long offerId, Long userId, Long warehouseId) {
        com.serp.domain.order.PurchaseOffer offer = purchaseOfferService.get(companyId, offerId);
        com.serp.domain.order.OfferStatus st = offer.getStatus();
        if (st == com.serp.domain.order.OfferStatus.DRAFT) {
            purchaseOfferService.transition(companyId, offerId, com.serp.domain.order.OfferStatus.SENT);
            st = com.serp.domain.order.OfferStatus.SENT;
        }
        if (st == com.serp.domain.order.OfferStatus.SENT) {
            purchaseOfferService.transition(companyId, offerId, com.serp.domain.order.OfferStatus.ACCEPTED);
        }
        com.serp.domain.order.PurchaseOrder order = purchaseOfferToOrderService.convert(companyId, userId, offerId, warehouseId);
        if (offer.getRequisitionId() != null) {
            requisitionRepository.findById(offer.getRequisitionId()).ifPresent(req -> {
                req.setStatus("COMPLETED");
                requisitionRepository.save(req);
            });
        }
        return order;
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
        if (r.getPriority() == null || r.getPriority().isBlank()) {
            r.setPriority("NORMAL");
        }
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
