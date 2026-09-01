package com.serp.service;

import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOfferOrder;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.repository.SalesOfferOrderRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.WarehouseRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 116 bölüm 4/21 - Satış Teklifi → Satış Siparişi dönüşümü.
 * Kullanıcı aksiyonuyla tetiklenir (otomatik DEĞİL). Teklif ACCEPTED olmalı ve daha önce
 * dönüştürülmemiş olmalı ({@code convertedOrderId == null}). Başarılı dönüşüm sonrası teklif
 * {@link OfferStatus#CONVERTED_TO_ORDER}'a geçer.
 */
@Service
public class SalesOfferToOrderService {

    private final SalesOfferRepository offerRepository;
    private final SalesOfferOrderRepository offerOrderRepository;
    private final SalesOrderService salesOrderService;
    private final WarehouseRepository warehouseRepository;

    public SalesOfferToOrderService(
            SalesOfferRepository offerRepository,
            SalesOfferOrderRepository offerOrderRepository,
            SalesOrderService salesOrderService,
            WarehouseRepository warehouseRepository) {
        this.offerRepository = offerRepository;
        this.offerOrderRepository = offerOrderRepository;
        this.salesOrderService = salesOrderService;
        this.warehouseRepository = warehouseRepository;
    }

    @Transactional
    public SalesOrder convert(Long companyId, Long userId, Long offerId, Long warehouseId) {
        SalesOffer offer = offerRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(offerId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Satış teklifi bulunamadı: " + offerId));
        if (offer.getStatus() != OfferStatus.ACCEPTED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca KABUL EDİLMİŞ teklif siparişe dönüştürülebilir (mevcut: " + offer.getStatus() + ").");
        }
        if (offer.getConvertedOrderId() != null || !offerOrderRepository.findByIdOfferId(offerId).isEmpty()) {
            throw new BusinessRuleViolationException("Bu teklif zaten bir siparişe dönüştürülmüş.");
        }

        SalesOrder order = new SalesOrder();
        order.setCustomerId(offer.getCustomerId());
        order.setWarehouseId(resolveWarehouse(companyId, warehouseId));
        order.setOrderDate(LocalDate.now());
        order.setCurrency(offer.getCurrency());
        order.setPaymentType(offer.getPaymentType());
        order.setSalesRepresentativeId(offer.getSalesRepresentativeId());
        order.setSourceOfferId(offer.getId());
        order.setNotes(offer.getNotes());
        for (SalesOfferItem oi : offer.getItems()) {
            SalesOrderItem line = new SalesOrderItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(oi.getQuantity());
            line.setUnit(oi.getUnit());
            line.setUnitPrice(oi.getUnitPrice());
            line.setVatRate(oi.getVatRate());
            line.setDiscountRate(oi.getDiscountRate());
            line.setOrder(order);
            order.getItems().add(line);
        }

        SalesOrder saved = salesOrderService.create(companyId, userId, order);

        offer.setConvertedOrderId(saved.getId());
        offer.setStatus(OfferStatus.CONVERTED_TO_ORDER);
        offer.setUpdatedAt(LocalDateTime.now());
        offerRepository.save(offer);
        offerOrderRepository.save(new SalesOfferOrder(offer.getId(), saved.getId()));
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
