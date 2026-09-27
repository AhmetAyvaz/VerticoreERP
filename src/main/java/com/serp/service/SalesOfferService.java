package com.serp.service;

import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOfferOrderRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.service.pricing.DocumentPricingService;
import com.serp.service.pricing.PricingOverrideService.LinePricing;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. PROGRESS madde 116 bölüm 4 - Satış Teklifi iş kuralları. Teklif STOK REZERVE ETMEZ,
 * {@code qty_reserved}/{@code current_stock}/cari bakiyeyi DEĞİŞTİRMEZ. Kabul edildiğinde
 * otomatik sipariş oluşmaz - dönüşüm ayrı bir kullanıcı aksiyonudur ({@link SalesOfferToOrderService}).
 */
@Service
public class SalesOfferService {

    private final SalesOfferRepository offerRepository;
    private final SalesOfferOrderRepository offerOrderRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final DocumentPricingService documentPricingService;
    private final ProductRepository productRepository;
    private final WorkflowEngine workflowEngine;

    public SalesOfferService(
            SalesOfferRepository offerRepository,
            SalesOfferOrderRepository offerOrderRepository,
            DocumentNumberGenerator documentNumberGenerator,
            DocumentPricingService documentPricingService,
            ProductRepository productRepository,
            WorkflowEngine workflowEngine) {
        this.workflowEngine = workflowEngine;
        this.offerRepository = offerRepository;
        this.offerOrderRepository = offerOrderRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.documentPricingService = documentPricingService;
        this.productRepository = productRepository;
    }

    /** bkz. PROGRESS madde 131 - Pricing Engine + KDV oranı ürün kartından (bkz. SalesOrderService). */
    private void applyEnginePricing(Long companyId, Long userId, SalesOffer offer) {
        for (SalesOfferItem it : offer.getItems()) {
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
                            .of(companyId, userId, "SALES_OFFER", PriceType.SALES)
                            .party("CUSTOMER", offer.getCustomerId())
                            .date(offer.getOfferDate() != null ? offer.getOfferDate() : LocalDate.now())
                            .currency(offer.getCurrency())
                            .line(offer.getId(), it.getId(), it.getProductId(), it.getQuantity(), it.getUnit())
                            .client(it.getUnitPrice(), null, Boolean.FALSE));
            applySplitPricing(it, lp);
        }
    }

    /** bkz. PROGRESS madde 155 FAZ 8 — split-iskonto modeli (bkz. SalesOrderService#applySplitPricing). */
    static void applySplitPricing(SalesOfferItem it, LinePricing lp) {
        if (lp.overridden) {
            if (lp.finalUnitPrice != null) {
                it.setUnitPrice(lp.finalUnitPrice.setScale(2, RoundingMode.HALF_UP));
            }
            return;
        }
        if (!lp.resolved || lp.baseUnitPrice == null) {
            return;
        }
        it.setUnitPrice(lp.baseUnitPrice.setScale(2, RoundingMode.HALF_UP));
        if (lp.hasEngineDiscounts()) {
            it.setDiscountRate(nzd(lp.discountRate1));
            it.setDiscount2(nzd(lp.discountRate2));
            it.setDiscount3(nzd(lp.discountRate3));
            if (lp.discountAmountPerUnit != null && lp.discountAmountPerUnit.signum() > 0) {
                it.setDiscountAmount(lp.discountAmountPerUnit
                        .multiply(nzd(it.getQuantity())).setScale(2, RoundingMode.HALF_UP));
            }
        }
    }

    private static BigDecimal nzd(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public List<SalesOffer> list(Long companyId) {
        return offerRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId);
    }

    public SalesOffer get(Long companyId, Long id) {
        return offerRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Satış teklifi bulunamadı: " + id));
    }

    @Transactional
    public SalesOffer create(Long companyId, Long userId, SalesOffer draft) {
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
                companyId, NumeratorObjectType.SALES_OFFER, null, "TEK", "SALES_OFFER"));
        applyEnginePricing(companyId, userId, draft);
        recalc(draft);
        return offerRepository.save(draft);
    }

    @Transactional
    public SalesOffer update(Long companyId, Long id, SalesOffer updated) {
        SalesOffer existing = get(companyId, id);
        if (existing.getStatus() != OfferStatus.DRAFT) {
            throw new BusinessRuleViolationException(
                    "Yalnızca TASLAK durumundaki teklif düzenlenebilir (mevcut: " + existing.getStatus()
                            + "). Değişiklik için yeni revizyon oluşturun.");
        }
        validate(updated);
        existing.setCustomerId(updated.getCustomerId());
        existing.setOfferDate(updated.getOfferDate());
        existing.setValidUntilDate(updated.getValidUntilDate());
        existing.setRevisionNo(updated.getRevisionNo() == null ? existing.getRevisionNo() : updated.getRevisionNo());
        existing.setCurrency(updated.getCurrency());
        existing.setPaymentType(updated.getPaymentType());
        existing.setSalesRepresentativeId(updated.getSalesRepresentativeId());
        existing.setNotes(updated.getNotes());
        existing.setTerms(updated.getTerms());
        existing.getItems().clear();
        for (SalesOfferItem item : updated.getItems()) {
            item.setId(null);
            item.setOffer(existing);
            existing.getItems().add(item);
        }
        existing.setUpdatedAt(LocalDateTime.now());
        applyEnginePricing(companyId, existing.getCreatedBy(), existing);
        recalc(existing);
        return offerRepository.save(existing);
    }

    @Transactional
    public SalesOffer transition(Long companyId, Long id, OfferStatus target) {
        SalesOffer offer = get(companyId, id);
        workflowEngine.assertTransition(companyId, "OFFER", offer.getStatus().name(), target.name(), offer);
        offer.setStatus(target);
        offer.setUpdatedAt(LocalDateTime.now());
        return offerRepository.save(offer);
    }

    @Transactional
    public void softDelete(Long companyId, Long id) {
        SalesOffer offer = get(companyId, id);
        if (offer.getConvertedOrderId() != null
                || !offerOrderRepository.findByIdOfferId(id).isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Siparişe dönüştürülmüş teklif silinemez (belge ilişkisi var). Önce iptal edin.");
        }
        offer.setIsDeleted(true);
        offer.setUpdatedAt(LocalDateTime.now());
        offerRepository.save(offer);
    }

    /** bkz. bölüm 4 - süresi geçen teklifler (SENT + valid_until < bugün) için toplu işaretleme
     * (scheduler yerine liste açılışında/istemci aksiyonuyla tetiklenebilir). */
    @Transactional
    public int markExpiredOffers(Long companyId) {
        int count = 0;
        LocalDate today = LocalDate.now();
        for (SalesOffer o : offerRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId)) {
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

    private void validate(SalesOffer offer) {
        if (offer.getCustomerId() == null) {
            throw new BusinessRuleViolationException("Müşteri zorunludur.");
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
        for (SalesOfferItem it : offer.getItems()) {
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

    private void recalc(SalesOffer offer) {
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal grand = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        for (SalesOfferItem it : offer.getItems()) {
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
