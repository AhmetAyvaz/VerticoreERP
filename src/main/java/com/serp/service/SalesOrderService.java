package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOrderDeliveryNoteRepository;
import com.serp.repository.SalesOrderInvoiceRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.service.pricing.DocumentPricingService;
import com.serp.service.pricing.PricingOverrideService.LinePricing;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. PROGRESS madde 116 bölüm 5/7/8/9/12 - Satış Siparişi iş kuralları ve durum makinesi.
 *
 * <ul>
 *   <li><b>APPROVED:</b> her kalem için kullanılabilir stok kontrol edilir ve {@code
 *       qty_reserved} atomik olarak artırılır ({@link StockReservationService}). Tüm işlem TEK
 *       {@code @Transactional} - bir kalem yetersizse önceki rezervasyonlar da rollback olur.</li>
 *   <li><b>Idempotency:</b> {@link WorkflowEngine} {@code from == to} geçişini reddeder;
 *       APPROVED bir sipariş tekrar APPROVE edilemez → çift rezervasyon YAPILMAZ.</li>
 *   <li><b>İptal:</b> yalnızca henüz sevk edilmemiş rezervasyon ({@code quantity -
 *       dispatched_quantity}) çözülür.</li>
 * </ul>
 */
@Service
public class SalesOrderService {

    private final SalesOrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final SalesOrderDeliveryNoteRepository orderDeliveryNoteRepository;
    private final SalesOrderInvoiceRepository orderInvoiceRepository;
    private final SalesRuleValidationService salesRuleValidationService;
    private final OrderReferenceValidator orderReferenceValidator;
    private final DocumentPricingService documentPricingService;
    private final ApprovalWorkflowService approvalWorkflowService;
    private final WorkflowEngine workflowEngine;
    private final OfferOrderLinkService offerOrderLinkService;
    private final KitComponentService kitComponentService;

    private static final String DOC_TYPE = "SALES_ORDER";

    public SalesOrderService(
            SalesOrderRepository orderRepository,
            ProductRepository productRepository,
            DocumentNumberGenerator documentNumberGenerator,
            SalesOrderDeliveryNoteRepository orderDeliveryNoteRepository,
            SalesOrderInvoiceRepository orderInvoiceRepository,
            SalesRuleValidationService salesRuleValidationService,
            OrderReferenceValidator orderReferenceValidator,
            DocumentPricingService documentPricingService,
            ApprovalWorkflowService approvalWorkflowService,
            WorkflowEngine workflowEngine,
            OfferOrderLinkService offerOrderLinkService,
            KitComponentService kitComponentService) {
        this.offerOrderLinkService = offerOrderLinkService;
        this.workflowEngine = workflowEngine;
        this.approvalWorkflowService = approvalWorkflowService;
        this.documentPricingService = documentPricingService;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.orderDeliveryNoteRepository = orderDeliveryNoteRepository;
        this.orderInvoiceRepository = orderInvoiceRepository;
        this.salesRuleValidationService = salesRuleValidationService;
        this.orderReferenceValidator = orderReferenceValidator;
        this.kitComponentService = kitComponentService;
    }

    public List<SalesOrder> list(Long companyId) {
        return orderRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId);
    }

    public SalesOrder get(Long companyId, Long id) {
        return orderRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Satış siparişi bulunamadı: " + id));
    }

    @Transactional
    public SalesOrder create(Long companyId, Long userId, SalesOrder draft) {
        validate(draft);
        validateReferencesAndRules(companyId, draft);
        draft.setId(null);
        draft.setCompanyId(companyId);
        draft.setCreatedBy(userId);
        draft.setCreatedAt(LocalDateTime.now());
        draft.setUpdatedAt(LocalDateTime.now());
        draft.setStatus(SalesOrderStatus.DRAFT);
        draft.setApprovalRejectionReason(null);
        for (SalesOrderItem it : draft.getItems()) {
            it.setOrder(draft);
            it.setDispatchedQuantity(BigDecimal.ZERO);
            it.setInvoicedQuantity(BigDecimal.ZERO);
        }
        draft.setOrderNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.SALES_ORDER, null, "SIP", "SALES_ORDER"));
        applyEnginePricing(companyId, userId, draft);
        recalc(draft);
        SalesOrder saved = orderRepository.save(draft);
        // bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" istemci-taraflı içe aktarma: kalemlerdeki
        // sourceOfferItemId'lerden kaynak teklifleri şimdi (kayıt anında) CONVERTED_TO_ORDER'a çeker.
        offerOrderLinkService.sync(saved);
        return saved;
    }

    @Transactional
    public SalesOrder update(Long companyId, Long id, SalesOrder updated) {
        SalesOrder existing = get(companyId, id);
        assertEditable(existing.getStatus());
        validate(updated);
        validateReferencesAndRules(companyId, updated);
        existing.setCustomerId(updated.getCustomerId());
        existing.setWarehouseId(updated.getWarehouseId());
        existing.setOrderDate(updated.getOrderDate());
        existing.setPromisedDeliveryDate(updated.getPromisedDeliveryDate());
        existing.setCustomerPoNumber(updated.getCustomerPoNumber());
        existing.setCurrency(updated.getCurrency());
        existing.setPaymentType(updated.getPaymentType());
        existing.setSalesRepresentativeId(updated.getSalesRepresentativeId());
        existing.setNotes(updated.getNotes());
        existing.setShipToName(updated.getShipToName());
        existing.setShipToPhone(updated.getShipToPhone());
        existing.setShipToAddress(updated.getShipToAddress());
        existing.setShipToCity(updated.getShipToCity());
        existing.setShipToDistrict(updated.getShipToDistrict());
        existing.setShipToPostalCode(updated.getShipToPostalCode());
        existing.setDeliveryMethod(updated.getDeliveryMethod());
        existing.setShippingCarrier(updated.getShippingCarrier());
        existing.getItems().clear();
        for (SalesOrderItem item : updated.getItems()) {
            item.setId(null);
            item.setOrder(existing);
            item.setDispatchedQuantity(BigDecimal.ZERO);
            item.setInvoicedQuantity(BigDecimal.ZERO);
            existing.getItems().add(item);
        }
        existing.setUpdatedAt(LocalDateTime.now());
        applyEnginePricing(companyId, existing.getCreatedBy(), existing);
        recalc(existing);
        SalesOrder saved = orderRepository.save(existing);
        // bkz. PROGRESS madde 155 FAZ 9 — güncellemede kaynak teklif bağı yeniden senkronize edilir
        // (kullanıcı forma yeni teklif çağırmış veya bağlı teklif kalemini silmiş olabilir).
        offerOrderLinkService.sync(saved);
        return saved;
    }

    /**
     * bkz. PROGRESS madde 131 (test.md BUG-01 / LOGIC-01 / LOGIC-05) - her kalem için Pricing
     * Engine çözülür: aktif cari anlaşma / fiyat listesi / ürün kartı fiyatı sunucuda yeniden
     * belirlenir (istemci fiyatı yalnızca yetkili override akışında korunur). KDV oranı boşsa
     * ürünün {@code salesVatRate}'inden alınır (sabit %20 varsayılanı kaldırıldı).
     */
    private void applyEnginePricing(Long companyId, Long userId, SalesOrder order) {
        if (order.getPriceLockedAt() != null) {
            return; // bkz. Faz S / S1e - fiyat kilitli: ödeme anı fiyatları yeniden hesaplanmaz
        }
        for (SalesOrderItem it : order.getItems()) {
            if (it.getProductId() == null) {
                continue;
            }
            if (it.getVatRate() == null) {
                productRepository.findById(it.getProductId())
                        .map(Product::getSalesVatRate)
                        .ifPresent(it::setVatRate);
            }
            LinePricing lp = documentPricingService.priceLine(
                    DocumentPricingService.Request
                            .of(companyId, userId, "SALES_ORDER", PriceType.SALES)
                            .party("CUSTOMER", order.getCustomerId())
                            .date(order.getOrderDate())
                            .currency(order.getCurrency())
                            .line(order.getId(), it.getId(), it.getProductId(), it.getQuantity(), it.getUnit())
                            .client(it.getUnitPrice(), null, Boolean.FALSE));
            applySplitPricing(it, lp);
        }
    }

    /**
     * bkz. PROGRESS madde 155 FAZ 8 — split-iskonto modeli: anlaşma yüzde iskontosu birim fiyata
     * GÖMÜLMEZ. Motor liste fiyatını {@code baseUnitPrice}'a, öncelikli iskontoları
     * {@code discountRate1..3}'e koyar → belge satırının İSK 1/2/3 % alanlarına yazılır.
     * Motor anlaşma iskontosu çözmediyse kullanıcının elle girdiği İSK'lar korunur.
     */
    static void applySplitPricing(SalesOrderItem it, LinePricing lp) {
        if (lp.overridden) {
            if (lp.finalUnitPrice != null) {
                it.setUnitPrice(lp.finalUnitPrice.setScale(2, java.math.RoundingMode.HALF_UP));
            }
            return;
        }
        if (!lp.resolved || lp.baseUnitPrice == null) {
            return;
        }
        it.setUnitPrice(lp.baseUnitPrice.setScale(2, java.math.RoundingMode.HALF_UP));
        if (lp.hasEngineDiscounts()) {
            it.setDiscountRate(nz(lp.discountRate1));
            it.setDiscount2(nz(lp.discountRate2));
            it.setDiscount3(nz(lp.discountRate3));
            if (lp.discountAmountPerUnit != null && lp.discountAmountPerUnit.signum() > 0) {
                it.setDiscountAmount(lp.discountAmountPerUnit
                        .multiply(nz(it.getQuantity())).setScale(2, java.math.RoundingMode.HALF_UP));
            }
        }
    }

    @Transactional
    public SalesOrder submitForApproval(Long companyId, Long id) {
        SalesOrder order = get(companyId, id);
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), SalesOrderStatus.PENDING_APPROVAL.name());
        order.setStatus(SalesOrderStatus.PENDING_APPROVAL);
        order.setUpdatedAt(LocalDateTime.now());
        // bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - tutar bazlı çok kademeli onay adımları üretilir.
        approvalWorkflowService.ensureSteps(companyId, "SALES_ORDER", id, order.getGrandTotal());
        return orderRepository.save(order);
    }

    @Transactional
    public SalesOrder rejectApproval(Long companyId, Long id, String reason) {
        SalesOrder order = get(companyId, id);
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), SalesOrderStatus.DRAFT.name());
        order.setStatus(SalesOrderStatus.DRAFT);
        order.setApprovalRejectionReason(reason);
        order.setUpdatedAt(LocalDateTime.now());
        approvalWorkflowService.reset(companyId, "SALES_ORDER", id);
        return orderRepository.save(order);
    }

    /** bkz. PROGRESS madde 123 bölüm 1 - "Toplu Onayla": DRAFT ise önce PENDING_APPROVAL'a alır,
     * sonra APPROVED'a çeker; PENDING_APPROVAL ise doğrudan onaylar. Zaten APPROVED/ileri durumdaki
     * sipariş no-op. */
    @Transactional
    public SalesOrder approveFromAnyState(Long companyId, Long id) {
        SalesOrder order = get(companyId, id);
        if (order.getStatus() == SalesOrderStatus.DRAFT) {
            submitForApproval(companyId, id);
        }
        SalesOrderStatus st = get(companyId, id).getStatus();
        if (st == SalesOrderStatus.PENDING_APPROVAL) {
            return approve(companyId, id);
        }
        if (st == SalesOrderStatus.APPROVED
                || st == SalesOrderStatus.PARTIALLY_FULFILLED
                || st == SalesOrderStatus.FULFILLED) {
            return get(companyId, id);
        }
        throw new BusinessRuleViolationException(
                "Sipariş bu durumdan onaylanamaz: " + st + " (" + order.getOrderNumber() + ").");
    }

    /**
     * bkz. bölüm 7 - kullanılabilir stok kontrolü + rezervasyon (atomik, eşzamanlılık güvenli).
     */
    @Transactional
    public SalesOrder approve(Long companyId, Long id) {
        SalesOrder order = get(companyId, id);
        // bkz. test.md §15 FAZ 2 - context'li overload: guard ifadesi (#doc) sipariş üzerinde değerlendirilir.
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), SalesOrderStatus.APPROVED.name(), order);
        // bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - tanımlı çok kademeli onay varsa TÜM adımlar
        // APPROVED olmadan sipariş onaylanamaz (kural yoksa isFullyApproved true → davranış değişmez).
        if (approvalWorkflowService.isRejected(companyId, "SALES_ORDER", id)) {
            throw new BusinessRuleViolationException("Bu sipariş onay akışında reddedildi; revize edip yeniden gönderin.");
        }
        if (!approvalWorkflowService.isFullyApproved(companyId, "SALES_ORDER", id)) {
            throw new BusinessRuleViolationException(
                    "Bu sipariş için çok kademeli onay tamamlanmadı ("
                            + "Satış > Onayımdaki Belgeler ekranından ilgili kademelerin onayını bekleyin).");
        }

        // bkz. PROGRESS madde 129 BUG-2 - pasif/silinmiş depoya rezervasyon YAPILMAZ.
        orderReferenceValidator.requireActiveWarehouse(companyId, order.getWarehouseId());

        // bkz. bölüm 28 - mevcut cari risk kontrolü (SALES_CUST_RISK_EXCEEDED_ACTION); yeni bir
        // paralel risk hesabı KURULMAZ, Fatura akışının kullandığı AYNI servis çağrılır.
        salesRuleValidationService.validateRiskLimit(companyId, order.getCustomerId(), order.getGrandTotal());

        Map<Long, Product> productById = productsForItems(order);
        for (SalesOrderItem it : order.getItems()) {
            Product p = productById.get(it.getProductId());
            String label = p != null ? p.getProductName() : ("#" + it.getProductId());
            // bkz. PROGRESS madde 191 - canlı bulgu (bug-hunting fork'u, 21. tur): kit kalemi
            // kit'in KENDİ (her zaman 0 olması gereken) stok alanına rezerve ediyordu - bileşenler
            // hiç rezerve edilmiyordu (aşırı satış riski). kitComponentService.reserve() kit ise
            // BOM'a göre bileşenlere uygular, değilse davranış AYNI kalır.
            kitComponentService.reserve(companyId, it.getProductId(), it.getQuantity(), label);
        }

        order.setStatus(SalesOrderStatus.APPROVED);
        order.setApprovalRejectionReason(null);
        order.setUpdatedAt(LocalDateTime.now());
        return orderRepository.save(order);
    }

    /**
     * bkz. bölüm 9 - iptal: YALNIZCA henüz sevk edilmemiş rezervasyon çözülür.
     * DRAFT/PENDING_APPROVAL'da rezervasyon yok - hiçbir stok işlemi yapılmaz.
     */
    @Transactional
    public SalesOrder cancel(Long companyId, Long id) {
        SalesOrder order = get(companyId, id);
        workflowEngine.assertTransition(companyId, DOC_TYPE, order.getStatus().name(), SalesOrderStatus.CANCELLED.name());

        boolean hadReservation = order.getStatus() == SalesOrderStatus.APPROVED
                || order.getStatus() == SalesOrderStatus.PARTIALLY_FULFILLED
                || order.getStatus() == SalesOrderStatus.FULFILLED;
        if (hadReservation) {
            for (SalesOrderItem it : order.getItems()) {
                // bkz. PROGRESS madde 195 - canlı bulgu: kısa-kapatılmış (shortClosed) bir kalemin
                // kalan rezervasyonu ShortCloseService tarafından ZATEN serbest bırakılmıştı -
                // burada TEKRAR release edilirse qty_reserved ürün-bazlı TEK sayaç olduğundan bu
                // ürünü paylaşan BAŞKA siparişlerin GEÇERLİ rezervasyonu yanlışlıkla düşürülür.
                if (it.isShortClosed()) {
                    continue;
                }
                BigDecimal remaining = nz(it.getQuantity()).subtract(nz(it.getDispatchedQuantity()));
                if (remaining.signum() > 0) {
                    kitComponentService.release(it.getProductId(), remaining);
                }
            }
        }
        order.setStatus(SalesOrderStatus.CANCELLED);
        order.setUpdatedAt(LocalDateTime.now());
        // bkz. PROGRESS madde 155 FAZ 9 — sipariş iptal → bağlı teklifler ACCEPTED'a döner
        // (geçerlilik tarihi geçmişse EXPIRED).
        offerOrderLinkService.revertAll(order);
        return orderRepository.save(order);
    }

    @Transactional
    public void softDelete(Long companyId, Long id) {
        SalesOrder order = get(companyId, id);
        if (order.getStatus() != SalesOrderStatus.DRAFT && order.getStatus() != SalesOrderStatus.CANCELLED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca TASLAK veya İPTAL durumundaki sipariş silinebilir (mevcut: " + order.getStatus() + ").");
        }
        // bkz. PROGRESS madde 155 FAZ 9 — taslak sipariş silinince de bağlı teklifler geri döner.
        offerOrderLinkService.revertAll(order);
        if (!orderDeliveryNoteRepository.findByIdOrderId(id).isEmpty()
                || !orderInvoiceRepository.findByIdOrderId(id).isEmpty()) {
            throw new BusinessRuleViolationException("Bağlı belge (İrsaliye/Fatura) olan sipariş silinemez.");
        }
        order.setIsDeleted(true);
        order.setUpdatedAt(LocalDateTime.now());
        orderRepository.save(order);
    }

    /**
     * bkz. bölüm 12 - bir İrsaliye/Fatura {@code dispatched_quantity}'yi güncelledikten sonra
     * çağrılır: APPROVED ↔ PARTIALLY_FULFILLED ↔ FULFILLED. Kaydeden çağıran sorumludur.
     */
    public void recomputeFulfillmentStatus(SalesOrder order) {
        if (order.getStatus() == SalesOrderStatus.CANCELLED
                || order.getStatus() == SalesOrderStatus.DRAFT
                || order.getStatus() == SalesOrderStatus.PENDING_APPROVAL) {
            return;
        }
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalDispatched = BigDecimal.ZERO;
        boolean anyDispatched = false;
        for (SalesOrderItem it : order.getItems()) {
            totalQty = totalQty.add(nz(it.getQuantity()));
            if (nz(it.getDispatchedQuantity()).signum() > 0) {
                anyDispatched = true;
            }
            // bkz. PROGRESS madde 155 FAZ 1 (Short-Close) - kısa-kapatılan kalem "kalanı sevk
            // edilmeyecek" demektir → sipariş kapanması için tam sevk edilmiş sayılır.
            totalDispatched = totalDispatched.add(
                    it.isShortClosed() ? nz(it.getQuantity()) : nz(it.getDispatchedQuantity()));
        }
        SalesOrderStatus target;
        if (!anyDispatched && totalDispatched.signum() <= 0) {
            target = SalesOrderStatus.APPROVED;
        } else if (totalDispatched.compareTo(totalQty) < 0) {
            target = SalesOrderStatus.PARTIALLY_FULFILLED;
        } else {
            target = SalesOrderStatus.FULFILLED;
        }
        // bkz. bölüm 12 - bu SİSTEM iç yeniden-hesabıdır (kullanıcı aksiyonu değil); miktarlardan
        // türetilen doğru durumu doğrudan yazar. State machine guard'ı yalnızca kullanıcı-
        // tetiklemeli geçişler (approve/cancel/submit) için geçerlidir.
        if (target != order.getStatus()) {
            order.setStatus(target);
            order.setUpdatedAt(LocalDateTime.now());
        }
    }

    private Map<Long, Product> productsForItems(SalesOrder order) {
        List<Long> ids = order.getItems().stream()
                .map(SalesOrderItem::getProductId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        return productRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
    }

    private void assertEditable(SalesOrderStatus status) {
        if (status != SalesOrderStatus.DRAFT) {
            throw new BusinessRuleViolationException(
                    "Yalnızca TASLAK durumundaki sipariş düzenlenebilir (mevcut: " + status
                            + "). Kilitli belgeyi değiştirmek için iptal edip yeni sipariş oluşturun.");
        }
    }

    /** bkz. PROGRESS madde 129 BUG-1 (referans bütünlüğü) + BUG-6 (KDV beyaz listesi).
     * {@link #validate} (null / işaret kontrolleri) BAŞARILI olduktan sonra çağrılır. */
    private void validateReferencesAndRules(Long companyId, SalesOrder order) {
        orderReferenceValidator.requireCustomer(companyId, order.getCustomerId());
        orderReferenceValidator.requireActiveWarehouse(companyId, order.getWarehouseId());
        orderReferenceValidator.requireProducts(
                companyId, order.getItems().stream().map(SalesOrderItem::getProductId).toList());
        orderReferenceValidator.requireAllowedVatRates(
                companyId, order.getItems().stream().map(SalesOrderItem::getVatRate).toList());
    }

    private void validate(SalesOrder order) {
        if (order.getDeliveryMethod() != null && !List.of("SHIPMENT", "PICKUP").contains(order.getDeliveryMethod())) {
            throw new BusinessRuleViolationException("Teslimat yöntemi SHIPMENT (kargo) veya PICKUP (gel-al) olmalıdır.");
        }
        if (order.getCustomerId() == null) {
            throw new BusinessRuleViolationException("Müşteri zorunludur.");
        }
        if (order.getWarehouseId() == null) {
            throw new BusinessRuleViolationException("Depo zorunludur.");
        }
        if (order.getOrderDate() == null) {
            throw new BusinessRuleViolationException("Sipariş tarihi zorunludur.");
        }
        if (order.getPromisedDeliveryDate() != null
                && order.getPromisedDeliveryDate().isBefore(order.getOrderDate())) {
            throw new BusinessRuleViolationException("Vaat edilen teslim tarihi sipariş tarihinden önce olamaz.");
        }
        if (order.getItems() == null || order.getItems().isEmpty()) {
            throw new BusinessRuleViolationException("En az bir kalem eklenmelidir.");
        }
        for (SalesOrderItem it : order.getItems()) {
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

    private void recalc(SalesOrder order) {
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal grand = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        for (SalesOrderItem it : order.getItems()) {
            // bkz. PROGRESS madde 155 FAZ 10 — % tavan yok; tek kural: satır neti < 0 olamaz.
            salesRuleValidationService.validateMaxDiscount(
                    order.getCompanyId(), it.getDiscountRate(), it.getDiscount2(), it.getDiscount3(),
                    it.getDiscountAmount(), it.getQuantity(), it.getUnitPrice(), null);
            LineTotals t = OrderPricing.line(it.getQuantity(), it.getUnitPrice(), it.getDiscountRate(), it.getDiscount2(), it.getDiscountAmount(), it.getVatRate());
            it.setLineTotal(t.net());
            net = net.add(t.net());
            vat = vat.add(t.vat());
            grand = grand.add(t.grand());
            discount = discount.add(OrderPricing.gross(it.getQuantity(), it.getUnitPrice()).subtract(t.net()));
        }
        order.setNetTotal(net);
        order.setVatTotal(vat);
        order.setGrandTotal(grand);
        order.setDiscountTotal(discount);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
