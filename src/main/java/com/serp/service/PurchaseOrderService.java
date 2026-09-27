package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderDeliveryNoteRepository;
import com.serp.repository.PurchaseOrderInvoiceRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.service.pricing.DocumentPricingService;
import com.serp.service.pricing.PricingOverrideService.LinePricing;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. PROGRESS madde 116 bölüm 17/19 - Satın Alma Siparişi. {@link SalesOrderService} ile
 * simetrik; rezervasyon yerine {@code qty_on_way} (beklenen tedarik). APPROVED tekrar
 * uygulanamaz ({@link WorkflowEngine} {@code from == to} reddeder) → çift artış YOK.
 */
@Service
public class PurchaseOrderService {

    private static final Logger log = LoggerFactory.getLogger(PurchaseOrderService.class);
    static final String MAX_STOCK_ACTION_PARAM = "PURCH_MAX_STOCK_EXCEEDED_ACTION";

    private final PurchaseOrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final StockReservationService stockReservationService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final PurchaseOrderDeliveryNoteRepository orderDeliveryNoteRepository;
    private final PurchaseOrderInvoiceRepository orderInvoiceRepository;
    private final OrderReferenceValidator orderReferenceValidator;
    private final SystemParameterService systemParameterService;
    private final DocumentPricingService documentPricingService;
    private final WorkflowEngine workflowEngine;
    private final RequisitionOrderLinkService requisitionOrderLinkService;

    private static final String DOC_TYPE = "PURCHASE_ORDER";

    /** bkz. PROGRESS madde 131 - Pricing Engine + KDV oranı ürün kartından (alış). */
    private void applyEnginePricing(Long companyId, Long userId, PurchaseOrder order) {
        for (PurchaseOrderItem it : order.getItems()) {
            if (it.getProductId() == null) {
                continue;
            }
            if (it.getVatRate() == null) {
                productRepository.findById(it.getProductId())
                        .map(Product::getPurchaseVatRate)
                        .ifPresent(it::setVatRate);
            }
            LinePricing lp = documentPricingService.priceLine(
                    DocumentPricingService.Request
                            .of(companyId, userId, "PURCHASE_ORDER", PriceType.PURCHASE)
                            .party("SUPPLIER", order.getSupplierId())
                            .date(order.getOrderDate() != null ? order.getOrderDate() : LocalDate.now())
                            .currency(order.getCurrency())
                            .line(order.getId(), it.getId(), it.getProductId(), it.getQuantity(), it.getUnit())
                            .client(it.getUnitPrice(), null, Boolean.FALSE));
            if (lp.resolved && lp.finalUnitPrice != null) {
                it.setUnitPrice(lp.finalUnitPrice.setScale(2, RoundingMode.HALF_UP));
            }
        }
    }

    public PurchaseOrderService(
            PurchaseOrderRepository orderRepository,
            ProductRepository productRepository,
            StockReservationService stockReservationService,
            DocumentNumberGenerator documentNumberGenerator,
            PurchaseOrderDeliveryNoteRepository orderDeliveryNoteRepository,
            PurchaseOrderInvoiceRepository orderInvoiceRepository,
            OrderReferenceValidator orderReferenceValidator,
            SystemParameterService systemParameterService,
            DocumentPricingService documentPricingService,
            WorkflowEngine workflowEngine,
            RequisitionOrderLinkService requisitionOrderLinkService) {
        this.requisitionOrderLinkService = requisitionOrderLinkService;
        this.workflowEngine = workflowEngine;
        this.documentPricingService = documentPricingService;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.stockReservationService = stockReservationService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.orderDeliveryNoteRepository = orderDeliveryNoteRepository;
        this.orderInvoiceRepository = orderInvoiceRepository;
        this.orderReferenceValidator = orderReferenceValidator;
        this.systemParameterService = systemParameterService;
    }

    public List<PurchaseOrder> list(Long companyId) {
        return orderRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId);
    }

    public PurchaseOrder get(Long companyId, Long id) {
        return orderRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Satın alma siparişi bulunamadı: " + id));
    }

    @Transactional
    public PurchaseOrder create(Long companyId, Long userId, PurchaseOrder draft) {
        validate(draft);
        validateReferencesAndRules(companyId, draft);
        draft.setId(null);
        draft.setCompanyId(companyId);
        draft.setCreatedBy(userId);
        draft.setCreatedAt(LocalDateTime.now());
        draft.setUpdatedAt(LocalDateTime.now());
        draft.setStatus(PurchaseOrderStatus.DRAFT);
        draft.setApprovalRejectionReason(null);
        for (PurchaseOrderItem it : draft.getItems()) {
            it.setOrder(draft);
            it.setReceivedQuantity(BigDecimal.ZERO);
            it.setInvoicedQuantity(BigDecimal.ZERO);
        }
        draft.setOrderNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.PURCHASE_ORDER, null, "SAS", "PURCHASE_ORDER"));
        applyEnginePricing(companyId, userId, draft);
        recalc(draft);
        PurchaseOrder saved = orderRepository.save(draft);
        requisitionOrderLinkService.sync(saved);
        return saved;
    }

    @Transactional
    public PurchaseOrder update(Long companyId, Long id, PurchaseOrder updated) {
        PurchaseOrder existing = get(companyId, id);
        if (existing.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessRuleViolationException(
                    "Yalnızca TASLAK durumundaki sipariş düzenlenebilir (mevcut: " + existing.getStatus() + ").");
        }
        validate(updated);
        validateReferencesAndRules(companyId, updated);
        existing.setSupplierId(updated.getSupplierId());
        existing.setWarehouseId(updated.getWarehouseId());
        existing.setOrderDate(updated.getOrderDate());
        existing.setExpectedDeliveryDate(updated.getExpectedDeliveryDate());
        existing.setSupplierReferenceNumber(updated.getSupplierReferenceNumber());
        existing.setCurrency(updated.getCurrency());
        existing.setPaymentType(updated.getPaymentType());
        existing.setNotes(updated.getNotes());
        existing.setPurchaserUserId(updated.getPurchaserUserId());
        existing.setDocumentDiscount(updated.getDocumentDiscount() == null ? BigDecimal.ZERO : updated.getDocumentDiscount());
        existing.getItems().clear();
        for (PurchaseOrderItem item : updated.getItems()) {
            item.setId(null);
            item.setOrder(existing);
            item.setReceivedQuantity(BigDecimal.ZERO);
            item.setInvoicedQuantity(BigDecimal.ZERO);
            existing.getItems().add(item);
        }
        existing.setUpdatedAt(LocalDateTime.now());
        applyEnginePricing(companyId, existing.getCreatedBy(), existing);
        recalc(existing);
        PurchaseOrder saved = orderRepository.save(existing);
        requisitionOrderLinkService.sync(saved);
        return saved;
    }

    @Transactional
    public PurchaseOrder submitForApproval(Long companyId, Long id) {
        PurchaseOrder order = get(companyId, id);
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), PurchaseOrderStatus.PENDING_APPROVAL.name(), order);
        order.setStatus(PurchaseOrderStatus.PENDING_APPROVAL);
        order.setUpdatedAt(LocalDateTime.now());
        return orderRepository.save(order);
    }

    @Transactional
    public PurchaseOrder rejectApproval(Long companyId, Long id, String reason) {
        PurchaseOrder order = get(companyId, id);
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), PurchaseOrderStatus.DRAFT.name(), order);
        order.setStatus(PurchaseOrderStatus.DRAFT);
        order.setApprovalRejectionReason(reason);
        order.setUpdatedAt(LocalDateTime.now());
        return orderRepository.save(order);
    }

    /** bkz. PROGRESS madde 123 bölüm 1 - "Toplu Onayla": DRAFT → PENDING_APPROVAL → APPROVED. */
    @Transactional
    public PurchaseOrder approveFromAnyState(Long companyId, Long id) {
        PurchaseOrder order = get(companyId, id);
        if (order.getStatus() == PurchaseOrderStatus.DRAFT) {
            submitForApproval(companyId, id);
        }
        PurchaseOrderStatus st = get(companyId, id).getStatus();
        if (st == PurchaseOrderStatus.PENDING_APPROVAL) {
            return approve(companyId, id);
        }
        if (st == PurchaseOrderStatus.APPROVED
                || st == PurchaseOrderStatus.PARTIALLY_RECEIVED
                || st == PurchaseOrderStatus.FULFILLED) {
            return get(companyId, id);
        }
        throw new BusinessRuleViolationException(
                "Sipariş bu durumdan onaylanamaz: " + st + " (" + order.getOrderNumber() + ").");
    }

    /** bkz. bölüm 17 - APPROVED: her kalem için {@code qty_on_way += quantity} (atomik). */
    @Transactional
    public PurchaseOrder approve(Long companyId, Long id) {
        PurchaseOrder order = get(companyId, id);
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), PurchaseOrderStatus.APPROVED.name(), order);

        // bkz. PROGRESS madde 129 BUG-2 - pasif/silinmiş depoya beklenen tedarik yazılmaz.
        orderReferenceValidator.requireActiveWarehouse(companyId, order.getWarehouseId());
        // bkz. PROGRESS madde 129 BUG-7 - Maksimum Stok Seviyesi aşımı politikası.
        assertMaxStockLevelNotExceeded(companyId, order);

        for (PurchaseOrderItem it : order.getItems()) {
            stockReservationService.addOnWay(it.getProductId(), it.getQuantity());
        }
        order.setStatus(PurchaseOrderStatus.APPROVED);
        order.setApprovalRejectionReason(null);
        order.setUpdatedAt(LocalDateTime.now());
        return orderRepository.save(order);
    }

    /** bkz. bölüm 19 - iptal edilen siparişin kalan {@code qty_on_way} miktarı çözülür. */
    @Transactional
    public PurchaseOrder cancel(Long companyId, Long id) {
        PurchaseOrder order = get(companyId, id);
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), PurchaseOrderStatus.CANCELLED.name(), order);
        boolean hadOnWay = order.getStatus() == PurchaseOrderStatus.APPROVED
                || order.getStatus() == PurchaseOrderStatus.PARTIALLY_RECEIVED
                || order.getStatus() == PurchaseOrderStatus.FULFILLED;
        if (hadOnWay) {
            for (PurchaseOrderItem it : order.getItems()) {
                BigDecimal remaining = nz(it.getQuantity()).subtract(nz(it.getReceivedQuantity()));
                if (remaining.signum() > 0) {
                    stockReservationService.releaseOnWay(it.getProductId(), remaining);
                }
            }
        }
        order.setStatus(PurchaseOrderStatus.CANCELLED);
        order.setUpdatedAt(LocalDateTime.now());
        PurchaseOrder saved = orderRepository.save(order);
        requisitionOrderLinkService.revertAll(saved);
        return saved;
    }

    @Transactional
    public void softDelete(Long companyId, Long id) {
        PurchaseOrder order = get(companyId, id);
        if (order.getStatus() != PurchaseOrderStatus.DRAFT && order.getStatus() != PurchaseOrderStatus.CANCELLED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca TASLAK veya İPTAL durumundaki sipariş silinebilir (mevcut: " + order.getStatus() + ").");
        }
        if (!orderDeliveryNoteRepository.findByIdOrderId(id).isEmpty()
                || !orderInvoiceRepository.findByIdOrderId(id).isEmpty()) {
            throw new BusinessRuleViolationException("Bağlı belge (İrsaliye/Fatura) olan sipariş silinemez.");
        }
        order.setIsDeleted(true);
        order.setUpdatedAt(LocalDateTime.now());
        orderRepository.save(order);
        requisitionOrderLinkService.revertAll(order);
    }

    /** bkz. bölüm 19 - mal kabul {@code received_quantity}'yi güncelledikten sonra çağrılır. */
    public void recomputeFulfillmentStatus(PurchaseOrder order) {
        if (order.getStatus() == PurchaseOrderStatus.CANCELLED
                || order.getStatus() == PurchaseOrderStatus.DRAFT
                || order.getStatus() == PurchaseOrderStatus.PENDING_APPROVAL) {
            return;
        }
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalReceived = BigDecimal.ZERO;
        for (PurchaseOrderItem it : order.getItems()) {
            totalQty = totalQty.add(nz(it.getQuantity()));
            totalReceived = totalReceived.add(nz(it.getReceivedQuantity()));
        }
        PurchaseOrderStatus target;
        if (totalReceived.signum() <= 0) {
            target = PurchaseOrderStatus.APPROVED;
        } else if (totalReceived.compareTo(totalQty) < 0) {
            target = PurchaseOrderStatus.PARTIALLY_RECEIVED;
        } else {
            target = PurchaseOrderStatus.FULFILLED;
        }
        // bkz. SalesOrderService.recomputeFulfillmentStatus AYNI gerekçe (sistem iç yeniden-hesabı).
        if (target != order.getStatus()) {
            order.setStatus(target);
            order.setUpdatedAt(LocalDateTime.now());
        }
    }

    /** bkz. PROGRESS madde 129 BUG-1 (referans bütünlüğü) + BUG-6 (KDV beyaz listesi). */
    private void validateReferencesAndRules(Long companyId, PurchaseOrder order) {
        orderReferenceValidator.requireSupplier(companyId, order.getSupplierId());
        orderReferenceValidator.requireActiveWarehouse(companyId, order.getWarehouseId());
        orderReferenceValidator.requireProducts(
                companyId, order.getItems().stream().map(PurchaseOrderItem::getProductId).toList());
        orderReferenceValidator.requireAllowedVatRates(
                companyId, order.getItems().stream().map(PurchaseOrderItem::getVatRate).toList());
    }

    /** bkz. PROGRESS madde 129 BUG-7 - onay anında öngörülen stok (mevcut + yoldaki + bu sipariş)
     * ürünün {@code max_stock_level}'ini aşarsa {@code PURCH_MAX_STOCK_EXCEEDED_ACTION} politikası:
     * {@code BLOCK} → istisna · {@code WARN} → log + devam · {@code ALLOW} (varsayılan) → sessiz. */
    private void assertMaxStockLevelNotExceeded(Long companyId, PurchaseOrder order) {
        String action = systemParameterService.getString(companyId, MAX_STOCK_ACTION_PARAM, "ALLOW");
        if ("ALLOW".equalsIgnoreCase(action)) {
            return;
        }
        for (PurchaseOrderItem it : order.getItems()) {
            Product p = productRepository.findByIdAndCompanyIdAndIsDeletedFalse(it.getProductId(), companyId).orElse(null);
            if (p == null || p.getMaxStockLevel() == null || p.getMaxStockLevel().signum() <= 0) {
                continue;
            }
            BigDecimal projected = nz(p.getCurrentStock()).add(nz(p.getQtyOnWay())).add(nz(it.getQuantity()));
            if (projected.compareTo(p.getMaxStockLevel()) > 0) {
                String msg = "Maksimum stok seviyesi aşılıyor: " + p.getProductName()
                        + " (öngörülen: " + strip(projected) + ", maks: " + strip(p.getMaxStockLevel()) + ").";
                if ("BLOCK".equalsIgnoreCase(action)) {
                    throw new BusinessRuleViolationException(msg + " Satın Alma Siparişi onaylanamaz.");
                }
                log.warn("PURCH_MAX_STOCK_EXCEEDED (WARN) - şirket {}, sipariş {}: {}",
                        companyId, order.getOrderNumber(), msg);
            }
        }
    }

    private static String strip(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).stripTrailingZeros().toPlainString();
    }

    private void validate(PurchaseOrder order) {
        if (order.getSupplierId() == null) {
            throw new BusinessRuleViolationException("Tedarikçi zorunludur.");
        }
        if (order.getWarehouseId() == null) {
            throw new BusinessRuleViolationException("Depo zorunludur.");
        }
        if (order.getOrderDate() == null) {
            throw new BusinessRuleViolationException("Sipariş tarihi zorunludur.");
        }
        if (order.getExpectedDeliveryDate() != null
                && order.getExpectedDeliveryDate().isBefore(order.getOrderDate())) {
            throw new BusinessRuleViolationException("Beklenen teslim tarihi sipariş tarihinden önce olamaz.");
        }
        if (order.getItems() == null || order.getItems().isEmpty()) {
            throw new BusinessRuleViolationException("En az bir kalem eklenmelidir.");
        }
        for (PurchaseOrderItem it : order.getItems()) {
            if (it.getProductId() == null) {
                throw new BusinessRuleViolationException("Kalem ürünü zorunludur.");
            }
            if (it.getQuantity() == null || it.getQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException("Miktar 0'dan büyük olmalıdır.");
            }
            if (it.getUnitPrice() == null || it.getUnitPrice().signum() < 0) {
                throw new BusinessRuleViolationException("Birim fiyat negatif olamaz.");
            }
            if (it.getDiscountRate() != null && it.getDiscountRate().signum() < 0) {
                throw new BusinessRuleViolationException("İskonto oranı negatif olamaz.");
            }
        }
    }

    private void recalc(PurchaseOrder order) {
        BigDecimal lineNetSum = BigDecimal.ZERO;
        BigDecimal lineDiscountSum = BigDecimal.ZERO;
        for (PurchaseOrderItem it : order.getItems()) {
            LineTotals t = OrderPricing.line(it.getQuantity(), it.getUnitPrice(),
                    it.getDiscountRate(), it.getDiscount2(), it.getDiscount3(), it.getDiscountAmount(), it.getVatRate());
            it.setLineTotal(t.net());
            lineNetSum = lineNetSum.add(t.net());
            lineDiscountSum = lineDiscountSum.add(OrderPricing.gross(it.getQuantity(), it.getUnitPrice()).subtract(t.net()));
        }

        // bkz. PROGRESS madde 157 - Dip / Genel İndirim: KDV'den ÖNCE, matrahı düşürür. Satır
        // netlerine orantısal dağıtılır → her satırın KDV'si azalan net üzerinden hesaplanır.
        BigDecimal docDiscount = nz(order.getDocumentDiscount());
        if (docDiscount.signum() < 0) {
            docDiscount = BigDecimal.ZERO;
        }
        if (docDiscount.compareTo(lineNetSum) > 0) {
            docDiscount = lineNetSum;
        }
        order.setDocumentDiscount(docDiscount);

        java.math.BigDecimal factor = lineNetSum.signum() > 0
                ? lineNetSum.subtract(docDiscount).divide(lineNetSum, 8, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ONE;

        BigDecimal vat = BigDecimal.ZERO;
        for (PurchaseOrderItem it : order.getItems()) {
            BigDecimal effNet = nz(it.getLineTotal()).multiply(factor).setScale(2, java.math.RoundingMode.HALF_UP);
            BigDecimal rate = nz(it.getVatRate());
            vat = vat.add(effNet.multiply(rate).divide(java.math.BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP));
        }

        order.setNetTotal(lineNetSum);              // Ara Toplam (Matrah - dip indirim öncesi)
        order.setDiscountTotal(lineDiscountSum);    // Satır İskontoları Toplamı
        order.setVatTotal(vat);                     // dip indirim sonrası KDV
        order.setGrandTotal(lineNetSum.subtract(docDiscount).add(vat));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
