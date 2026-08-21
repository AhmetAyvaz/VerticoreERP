package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.StockMovementType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.serp.repository.DeliveryNoteRepository;

/**
 * Acik irsaliye onayi (stok hareketi) ve iptali (otomatik ters stok kaydi)
 * (bkz. serp-spec.md SS1.7, SS2.6 ve SS15 madde 4b). delivery_notes
 * semasinda ayri bir DRAFT/APPROVED durumu yoktur (durum OPEN olarak
 * baslar); bu nedenle "onay", irsaliyenin olusturuldugu anda stok
 * hareketiyle birlikte uygulanir.
 */
@Service
public class DeliveryNoteService {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final StockMovementService stockMovementService;
    private final SalesRuleValidationService salesRuleValidationService;

    public DeliveryNoteService(
            DeliveryNoteRepository deliveryNoteRepository,
            StockMovementService stockMovementService,
            SalesRuleValidationService salesRuleValidationService) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.salesRuleValidationService = salesRuleValidationService;
    }

    /** Yeni acik irsaliyeyi kaydeder ve yonune gore stok hareketini (IRSALIYE_GIRIS/IRSALIYE_CIKIS) olusturur. */
    @Transactional
    public DeliveryNote create(DeliveryNote deliveryNote) {
        if (deliveryNote.getDirection() == Direction.SALES) {
            salesRuleValidationService.validateDeliveryNoteDeadline(
                    deliveryNote.getCompanyId(), deliveryNote.getPartyId(), Direction.SALES);
        }
        deliveryNote.setStatus(DeliveryNoteStatus.OPEN);
        deliveryNote.setCreatedAt(LocalDateTime.now());
        DeliveryNote saved = deliveryNoteRepository.save(deliveryNote);
        applyStock(saved);
        return saved;
    }

    /**
     * Irsaliye iptali: stok otomatik olarak ters kayitla (IRSALIYE_IPTAL)
     * duzeltilir - manuel duzeltme gerekmez (bkz. SS1.7 [YENI]).
     */
    @Transactional
    public DeliveryNote cancel(Long deliveryNoteId) {
        DeliveryNote deliveryNote = deliveryNoteRepository
                .findById(deliveryNoteId)
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadi: id=" + deliveryNoteId));
        if (deliveryNote.getStatus() != DeliveryNoteStatus.OPEN) {
            throw new IllegalStateException("Sadece OPEN durumundaki irsaliye iptal edilebilir: id=" + deliveryNoteId);
        }
        reverseStock(deliveryNote);
        deliveryNote.setStatus(DeliveryNoteStatus.CANCELLED);
        return deliveryNoteRepository.save(deliveryNote);
    }

    /**
     * bkz. PROGRESS.md madde 39 - Irsaliye Listesi "Duzenle" aksiyonu: yalnizca OPEN irsaliye
     * icin. Irsaliye olusturulunca stok ANINDA hareket ettigi icin (bkz. create()), duzenlemede
     * ONCE eski kalemlerin stok etkisi ters kayitla (IRSALIYE_IPTAL) geri alinir, SONRA yeni
     * kalemlerle stok tekrar hareket ettirilir (IRSALIYE_GIRIS/CIKIS) - net etki, kullanicinin
     * yeni girdigi miktarlarla birebir eslesir; durum/kayit numarasi degismez.
     */
    @Transactional
    public DeliveryNote update(Long deliveryNoteId, DeliveryNote updated) {
        DeliveryNote existing = deliveryNoteRepository
                .findById(deliveryNoteId)
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadi: id=" + deliveryNoteId));
        if (existing.getStatus() != DeliveryNoteStatus.OPEN) {
            throw new IllegalStateException("Sadece OPEN durumundaki irsaliye duzenlenebilir: id=" + deliveryNoteId);
        }
        reverseStock(existing);

        existing.setPartyType(updated.getPartyType());
        existing.setPartyId(updated.getPartyId());
        existing.setWarehouseId(updated.getWarehouseId());
        existing.setDeliveryDate(updated.getDeliveryDate());
        existing.setShippingAddressId(updated.getShippingAddressId());
        existing.setActualShipDate(updated.getActualShipDate());
        existing.setVehiclePlate(updated.getVehiclePlate());
        existing.setCarrierTaxNumber(updated.getCarrierTaxNumber());
        existing.setDriverName(updated.getDriverName());
        existing.getItems().clear();
        for (DeliveryNoteItem item : updated.getItems()) {
            item.setDeliveryNote(existing);
            existing.getItems().add(item);
        }

        DeliveryNote saved = deliveryNoteRepository.save(existing);
        applyStock(saved);
        return saved;
    }

    private void applyStock(DeliveryNote saved) {
        StockMovementType movementType =
                saved.getDirection() == Direction.SALES ? StockMovementType.IRSALIYE_CIKIS : StockMovementType.IRSALIYE_GIRIS;
        for (DeliveryNoteItem item : saved.getItems()) {
            if (saved.getDirection() == Direction.SALES) {
                stockMovementService.recordOut(
                        saved.getCompanyId(), item.getProductId(), saved.getWarehouseId(), movementType, saved.getId(),
                        baseUnitQuantity(item), item.getUnitPrice());
            } else {
                stockMovementService.recordIn(
                        saved.getCompanyId(), item.getProductId(), saved.getWarehouseId(), movementType, saved.getId(),
                        baseUnitQuantity(item), item.getUnitPrice());
            }
        }
    }

    /** Orijinal hareket SALES ise stok cikisiydi -> ters kayit giris; PURCHASE ise tam tersi. */
    private void reverseStock(DeliveryNote deliveryNote) {
        for (DeliveryNoteItem item : deliveryNote.getItems()) {
            if (deliveryNote.getDirection() == Direction.SALES) {
                stockMovementService.recordIn(
                        deliveryNote.getCompanyId(), item.getProductId(), deliveryNote.getWarehouseId(),
                        StockMovementType.IRSALIYE_IPTAL, deliveryNote.getId(), baseUnitQuantity(item), item.getUnitPrice());
            } else {
                stockMovementService.recordOut(
                        deliveryNote.getCompanyId(), item.getProductId(), deliveryNote.getWarehouseId(),
                        StockMovementType.IRSALIYE_IPTAL, deliveryNote.getId(), baseUnitQuantity(item), item.getUnitPrice());
            }
        }
    }

    /** bkz. GÖREV bölüm 4 (madde 46) - stok DAİMA Ana Birim cinsinden hareket eder; İkincil
     * Birim (orn. KOLİ) seçilen bir satırda gerçek stok etkisi Miktar × Çarpan kadardır. */
    private BigDecimal baseUnitQuantity(DeliveryNoteItem item) {
        BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
        return item.getQuantity().multiply(multiplier);
    }
}
