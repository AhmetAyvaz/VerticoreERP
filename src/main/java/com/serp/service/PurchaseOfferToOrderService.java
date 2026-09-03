package com.serp.service;

import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.PurchaseOffer;
import com.serp.domain.order.PurchaseOfferItem;
import com.serp.domain.order.PurchaseOfferOrder;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.repository.PurchaseOfferOrderRepository;
import com.serp.repository.PurchaseOfferRepository;
import com.serp.repository.WarehouseRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 116 bölüm 20/21 - Satın Alma Teklifi → Satın Alma Siparişi dönüşümü. */
@Service
public class PurchaseOfferToOrderService {

    private final PurchaseOfferRepository offerRepository;
    private final PurchaseOfferOrderRepository offerOrderRepository;
    private final PurchaseOrderService purchaseOrderService;
    private final WarehouseRepository warehouseRepository;

    public PurchaseOfferToOrderService(
            PurchaseOfferRepository offerRepository,
            PurchaseOfferOrderRepository offerOrderRepository,
            PurchaseOrderService purchaseOrderService,
            WarehouseRepository warehouseRepository) {
        this.offerRepository = offerRepository;
        this.offerOrderRepository = offerOrderRepository;
        this.purchaseOrderService = purchaseOrderService;
        this.warehouseRepository = warehouseRepository;
    }

    @Transactional
    public PurchaseOrder convert(Long companyId, Long userId, Long offerId, Long warehouseId) {
        PurchaseOffer offer = offerRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(offerId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Satın alma teklifi bulunamadı: " + offerId));
        if (offer.getStatus() != OfferStatus.ACCEPTED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca KABUL EDİLMİŞ teklif siparişe dönüştürülebilir (mevcut: " + offer.getStatus() + ").");
        }
        if (offer.getConvertedOrderId() != null || !offerOrderRepository.findByIdOfferId(offerId).isEmpty()) {
            throw new BusinessRuleViolationException("Bu teklif zaten bir siparişe dönüştürülmüş.");
        }

        PurchaseOrder order = new PurchaseOrder();
        order.setSupplierId(offer.getSupplierId());
        order.setWarehouseId(resolveWarehouse(companyId, warehouseId));
        order.setOrderDate(LocalDate.now());
        order.setCurrency(offer.getCurrency());
        order.setPaymentType(offer.getPaymentType());
        order.setSourceOfferId(offer.getId());
        order.setNotes(offer.getNotes());
        for (PurchaseOfferItem oi : offer.getItems()) {
            PurchaseOrderItem line = new PurchaseOrderItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(oi.getQuantity());
            line.setUnit(oi.getUnit());
            line.setUnitPrice(oi.getUnitPrice());
            line.setVatRate(oi.getVatRate());
            line.setDiscountRate(oi.getDiscountRate());
            line.setDiscount2(oi.getDiscount2());
            line.setDiscountAmount(oi.getDiscountAmount());
            line.setOrder(order);
            order.getItems().add(line);
        }

        PurchaseOrder saved = purchaseOrderService.create(companyId, userId, order);

        offer.setConvertedOrderId(saved.getId());
        offer.setStatus(OfferStatus.CONVERTED_TO_ORDER);
        offer.setUpdatedAt(LocalDateTime.now());
        offerRepository.save(offer);
        offerOrderRepository.save(new PurchaseOfferOrder(offer.getId(), saved.getId()));
        return saved;
    }

    /** bkz. PROGRESS madde 123 bölüm 2 - Satın Alma Teklif Listesi "Toplu İşlemler > Tek Siparişte
     * Birleştir". Aynı tedarikçiye ait, KABUL EDİLMİŞ ve daha önce dönüştürülmemiş birden çok
     * teklifin kalemlerini TEK bir Satın Alma Siparişi TASLAĞInda toplar; her teklif için
     * {@link PurchaseOfferOrder} join satırı kurulur ve teklif CONVERTED_TO_ORDER'a çekilir. */
    @Transactional
    public PurchaseOrder convertMany(Long companyId, Long userId, java.util.List<Long> offerIds, Long warehouseId) {
        if (offerIds == null || offerIds.isEmpty()) {
            throw new BusinessRuleViolationException("Birleştirilecek en az bir teklif seçiniz.");
        }
        java.util.List<PurchaseOffer> offers = offerIds.stream().distinct()
                .map(oid -> offerRepository.findByIdAndCompanyIdAndIsDeletedFalse(oid, companyId)
                        .orElseThrow(() -> new BusinessRuleViolationException("Satın alma teklifi bulunamadı: " + oid)))
                .toList();
        for (PurchaseOffer offer : offers) {
            if (offer.getStatus() != OfferStatus.ACCEPTED) {
                throw new BusinessRuleViolationException(
                        "Yalnızca KABUL EDİLMİŞ teklifler siparişte birleştirilebilir (" + offer.getOfferNumber()
                                + ": " + offer.getStatus() + ").");
            }
            if (offer.getConvertedOrderId() != null || !offerOrderRepository.findByIdOfferId(offer.getId()).isEmpty()) {
                throw new BusinessRuleViolationException(
                        "Teklif zaten bir siparişe dönüştürülmüş: " + offer.getOfferNumber());
            }
        }
        if (offers.stream().map(PurchaseOffer::getSupplierId).distinct().count() > 1) {
            throw new BusinessRuleViolationException("Farklı carilere ait teklifler tek bir siparişte toplanamaz!");
        }

        PurchaseOffer first = offers.get(0);
        PurchaseOrder order = new PurchaseOrder();
        order.setSupplierId(first.getSupplierId());
        order.setWarehouseId(resolveWarehouse(companyId, warehouseId));
        order.setOrderDate(LocalDate.now());
        order.setCurrency(first.getCurrency());
        order.setPaymentType(first.getPaymentType());
        order.setNotes(offers.stream().map(PurchaseOffer::getOfferNumber)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining(", ")));
        for (PurchaseOffer offer : offers) {
            for (PurchaseOfferItem oi : offer.getItems()) {
                PurchaseOrderItem line = new PurchaseOrderItem();
                line.setProductId(oi.getProductId());
                line.setQuantity(oi.getQuantity());
                line.setUnit(oi.getUnit());
                line.setUnitPrice(oi.getUnitPrice());
                line.setVatRate(oi.getVatRate());
                line.setDiscountRate(oi.getDiscountRate());
                line.setDiscount2(oi.getDiscount2());
                line.setDiscountAmount(oi.getDiscountAmount());
            line.setDiscount2(oi.getDiscount2());
            line.setDiscountAmount(oi.getDiscountAmount());
                line.setOrder(order);
                order.getItems().add(line);
            }
        }

        PurchaseOrder saved = purchaseOrderService.create(companyId, userId, order);
        for (PurchaseOffer offer : offers) {
            offer.setConvertedOrderId(saved.getId());
            offer.setStatus(OfferStatus.CONVERTED_TO_ORDER);
            offer.setUpdatedAt(LocalDateTime.now());
            offerRepository.save(offer);
            offerOrderRepository.save(new PurchaseOfferOrder(offer.getId(), saved.getId()));
        }
        return saved;
    }

    private Long resolveWarehouse(Long companyId, Long requested) {
        if (requested != null) {
            return requested;
        }
        return warehouseRepository.findByCompanyIdAndIsDefaultTrueAndIsDeletedFalse(companyId).stream()
                .findFirst()
                .map(w -> w.getId())
                .orElseGet(() -> warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                        .findFirst()
                        .map(w -> w.getId())
                        .orElse(null));
    }
}
