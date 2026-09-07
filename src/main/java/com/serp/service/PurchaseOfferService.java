package com.serp.service;

import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.PurchaseOffer;
import com.serp.domain.order.PurchaseOfferItem;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.PurchaseOfferOrderRepository;
import com.serp.repository.PurchaseOfferRepository;
import com.serp.service.PricingCalculator.LineTotals;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. PROGRESS madde 116 bölüm 20 - Satın Alma Teklifi. {@link SalesOfferService} ile
 * simetrik: stok artırmaz, {@code qty_on_way} artırmaz, fiziksel stok değiştirmez.
 */
@Service
public class PurchaseOfferService {

    private final PurchaseOfferRepository offerRepository;
    private final PurchaseOfferOrderRepository offerOrderRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final com.serp.repository.PurchaseRequisitionRepository requisitionRepository;
    private final com.serp.repository.PurchaseRequisitionItemRepository requisitionItemRepository;
    private final WorkflowEngine workflowEngine;

    public PurchaseOfferService(
            PurchaseOfferRepository offerRepository,
            PurchaseOfferOrderRepository offerOrderRepository,
            DocumentNumberGenerator documentNumberGenerator,
            com.serp.repository.PurchaseRequisitionRepository requisitionRepository,
            com.serp.repository.PurchaseRequisitionItemRepository requisitionItemRepository,
            WorkflowEngine workflowEngine) {
        this.offerRepository = offerRepository;
        this.offerOrderRepository = offerOrderRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.requisitionRepository = requisitionRepository;
        this.requisitionItemRepository = requisitionItemRepository;
        this.workflowEngine = workflowEngine;
    }

    public List<PurchaseOffer> list(Long companyId) {
        return offerRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId);
    }

    public List<PurchaseOffer> listByRequisition(Long companyId, Long requisitionId) {
        return offerRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .filter(o -> requisitionId.equals(o.getRequisitionId()))
                .toList();
    }

    /** bkz. PROGRESS madde 136 MODÜL 3 - talepten seçilen tedarikçilere DRAFT teklif üretir (RFQ). */
    @Transactional
    public List<PurchaseOffer> createFromRequisition(Long companyId, Long userId, Long requisitionId, List<Long> supplierIds) {
        com.serp.domain.purchase.PurchaseRequisition req = requisitionRepository.findById(requisitionId)
                .filter(r -> companyId.equals(r.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Satın alma talebi bulunamadı"));
        List<com.serp.domain.purchase.PurchaseRequisitionItem> items = requisitionItemRepository.findByRequisitionId(requisitionId);
        List<com.serp.domain.purchase.PurchaseRequisitionItem> withProduct = items.stream()
                .filter(it -> it.getProductId() != null).toList();
        if (withProduct.isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Talep kalemlerinde ürün seçili değil. RFQ göndermek için kalemlere ürün seçin.");
        }
        if (supplierIds == null || supplierIds.isEmpty()) {
            throw new BusinessRuleViolationException("En az bir tedarikçi seçin.");
        }
        List<PurchaseOffer> created = new java.util.ArrayList<>();
        for (Long supplierId : supplierIds) {
            PurchaseOffer draft = new PurchaseOffer();
            draft.setSupplierId(supplierId);
            draft.setOfferDate(LocalDate.now());
            draft.setRequisitionId(requisitionId);
            draft.setNotes("Talep " + req.getRequisitionNo() + " için RFQ");
            for (com.serp.domain.purchase.PurchaseRequisitionItem ri : withProduct) {
                PurchaseOfferItem oi = new PurchaseOfferItem();
                oi.setProductId(ri.getProductId());
                oi.setQuantity(ri.getQuantity());
                oi.setUnit(ri.getUnit());
                oi.setUnitPrice(ri.getEstimatedUnitPrice() == null ? BigDecimal.ZERO : ri.getEstimatedUnitPrice());
                draft.getItems().add(oi);
            }
            created.add(create(companyId, userId, draft));
        }
        if (!"COMPLETED".equals(req.getStatus()) && !"CANCELLED".equals(req.getStatus())) {
            req.setStatus("RFQ_SENT");
            requisitionRepository.save(req);
        }
        return created;
    }

    public PurchaseOffer get(Long companyId, Long id) {
        return offerRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Satın alma teklifi bulunamadı: " + id));
    }

    @Transactional
    public PurchaseOffer create(Long companyId, Long userId, PurchaseOffer draft) {
        validate(draft);
        draft.setId(null);
        draft.setCompanyId(companyId);
        draft.setCreatedBy(userId);
        draft.setCreatedAt(LocalDateTime.now());
        draft.setUpdatedAt(LocalDateTime.now());
        draft.setStatus(OfferStatus.DRAFT);
        draft.setConvertedOrderId(null);
        if (draft.getRevisionNo() == null) {
            draft.setRevisionNo(0);
        }
        draft.getItems().forEach(it -> it.setOffer(draft));
        draft.setOfferNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.PURCHASE_OFFER, null, "STEK", "PURCHASE_OFFER"));
        recalc(draft);
        return offerRepository.save(draft);
    }

    @Transactional
    public PurchaseOffer update(Long companyId, Long id, PurchaseOffer updated) {
        PurchaseOffer existing = get(companyId, id);
        if (existing.getStatus() != OfferStatus.DRAFT) {
            throw new BusinessRuleViolationException(
                    "Yalnızca TASLAK durumundaki teklif düzenlenebilir (mevcut: " + existing.getStatus() + ").");
        }
        validate(updated);
        existing.setSupplierId(updated.getSupplierId());
        existing.setOfferDate(updated.getOfferDate());
        existing.setValidUntilDate(updated.getValidUntilDate());
        existing.setRevisionNo(updated.getRevisionNo() == null ? existing.getRevisionNo() : updated.getRevisionNo());
        existing.setCurrency(updated.getCurrency());
        existing.setPaymentType(updated.getPaymentType());
        existing.setNotes(updated.getNotes());
        existing.setTerms(updated.getTerms());
        // bkz. PROGRESS madde 136 MODÜL 3 - RFQ bağlantısı + teslim süresi düzenlenebilir.
        existing.setDeliveryDays(updated.getDeliveryDays());
        if (updated.getRequisitionId() != null) {
            existing.setRequisitionId(updated.getRequisitionId());
        }
        existing.getItems().clear();
        for (PurchaseOfferItem item : updated.getItems()) {
            item.setId(null);
            item.setOffer(existing);
            existing.getItems().add(item);
        }
        existing.setUpdatedAt(LocalDateTime.now());
        recalc(existing);
        return offerRepository.save(existing);
    }

    @Transactional
    public PurchaseOffer transition(Long companyId, Long id, OfferStatus target) {
        PurchaseOffer offer = get(companyId, id);
        workflowEngine.assertTransition("OFFER", offer.getStatus().name(), target.name(), offer);
        offer.setStatus(target);
        offer.setUpdatedAt(LocalDateTime.now());
        return offerRepository.save(offer);
    }

    @Transactional
    public void softDelete(Long companyId, Long id) {
        PurchaseOffer offer = get(companyId, id);
        if (offer.getConvertedOrderId() != null || !offerOrderRepository.findByIdOfferId(id).isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Siparişe dönüştürülmüş teklif silinemez (belge ilişkisi var). Önce iptal edin.");
        }
        offer.setIsDeleted(true);
        offer.setUpdatedAt(LocalDateTime.now());
        offerRepository.save(offer);
    }

    @Transactional
    public int markExpiredOffers(Long companyId) {
        int count = 0;
        LocalDate today = LocalDate.now();
        for (PurchaseOffer o : offerRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
            if (o.getStatus() == OfferStatus.SENT
                    && o.getValidUntilDate() != null
                    && o.getValidUntilDate().isBefore(today)) {
                o.setStatus(OfferStatus.EXPIRED);
                o.setUpdatedAt(LocalDateTime.now());
                offerRepository.save(o);
                count++;
            }
        }
        return count;
    }

    private void validate(PurchaseOffer offer) {
        if (offer.getSupplierId() == null) {
            throw new BusinessRuleViolationException("Tedarikçi zorunludur.");
        }
        if (offer.getOfferDate() == null) {
            throw new BusinessRuleViolationException("Teklif tarihi zorunludur.");
        }
        if (offer.getValidUntilDate() != null && offer.getValidUntilDate().isBefore(offer.getOfferDate())) {
            throw new BusinessRuleViolationException("Son geçerlilik tarihi teklif tarihinden önce olamaz.");
        }
        if (offer.getItems() == null || offer.getItems().isEmpty()) {
            throw new BusinessRuleViolationException("En az bir kalem eklenmelidir.");
        }
        for (PurchaseOfferItem it : offer.getItems()) {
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

    private void recalc(PurchaseOffer offer) {
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal grand = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        for (PurchaseOfferItem it : offer.getItems()) {
            LineTotals t = OrderPricing.line(it.getQuantity(), it.getUnitPrice(), it.getDiscountRate(), it.getDiscount2(), it.getDiscountAmount(), it.getVatRate());
            it.setLineTotal(t.net());
            net = net.add(t.net());
            vat = vat.add(t.vat());
            grand = grand.add(t.grand());
            discount = discount.add(OrderPricing.gross(it.getQuantity(), it.getUnitPrice()).subtract(t.net()));
        }
        offer.setNetTotal(net);
        offer.setVatTotal(vat);
        offer.setGrandTotal(grand);
        offer.setDiscountTotal(discount);
    }
}
