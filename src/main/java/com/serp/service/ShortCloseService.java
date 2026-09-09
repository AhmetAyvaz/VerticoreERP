package com.serp.service;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SalesOrderRepository;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 1 —
 * KURAL 3: Parçalı Kapama / Kısa Kapama (Short-Close).
 *
 * <p>Bir kalem parçalı sevk/fatura edildiğinde ve kalanı bir daha sevk/fatura edilmeyecekse,
 * kalem (veya belge) "kısa-kapatılır": {@code RemainingQty} 0'a çekilir, sürecin ilerleme
 * durumu %100 kapandı olur. Fiziksel stok / cari bakiye / muhasebe ETKİSİ YOKTUR — yalnızca
 * "artık beklenmiyor" işaretidir. Geri alınabilir (reopen).
 */
@Service
public class ShortCloseService {

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOfferRepository salesOfferRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final SalesOrderService salesOrderService;

    public ShortCloseService(SalesOrderRepository salesOrderRepository,
            SalesOfferRepository salesOfferRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            SalesOrderService salesOrderService) {
        this.salesOrderRepository = salesOrderRepository;
        this.salesOfferRepository = salesOfferRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.salesOrderService = salesOrderService;
    }

    // ─────────────────────────── SATIŞ SİPARİŞİ ───────────────────────────

    @Transactional
    public SalesOrder shortCloseOrderLine(Long companyId, Long orderId, Long lineId, boolean close) {
        SalesOrder order = requireOrder(companyId, orderId);
        SalesOrderItem line = order.getItems().stream().filter(i -> i.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Sipariş kalemi bulunamadı: " + lineId));
        line.setShortClosed(close);
        salesOrderService.recomputeFulfillmentStatus(order);
        order.setShortClosed(order.getItems().stream().allMatch(SalesOrderItem::isShortClosed)
                || order.getStatus() == SalesOrderStatus.FULFILLED
                        && order.getItems().stream().anyMatch(SalesOrderItem::isShortClosed));
        order.setUpdatedAt(LocalDateTime.now());
        return salesOrderRepository.save(order);
    }

    /** Siparişin kalanı sevk/fatura edilmeyecek TÜM kalemlerini kısa-kapatır. */
    @Transactional
    public SalesOrder shortCloseOrder(Long companyId, Long orderId) {
        SalesOrder order = requireOrder(companyId, orderId);
        if (order.getStatus() == SalesOrderStatus.CANCELLED || order.getStatus() == SalesOrderStatus.DRAFT
                || order.getStatus() == SalesOrderStatus.PENDING_APPROVAL) {
            throw new BusinessRuleViolationException(
                    "Yalnızca onaylanmış/kısmen sevk edilmiş sipariş kısa-kapatılabilir.");
        }
        for (SalesOrderItem line : order.getItems()) {
            if (line.getRemainingDeliveryQuantity().signum() > 0 || line.getRemainingInvoiceQuantity().signum() > 0) {
                line.setShortClosed(true);
            }
        }
        order.setShortClosed(true);
        salesOrderService.recomputeFulfillmentStatus(order);
        order.setUpdatedAt(LocalDateTime.now());
        return salesOrderRepository.save(order);
    }

    // ─────────────────────────── SATIŞ TEKLİFİ ───────────────────────────

    @Transactional
    public SalesOffer shortCloseOfferLine(Long companyId, Long offerId, Long lineId, boolean close) {
        SalesOffer offer = salesOfferRepository.findById(offerId)
                .filter(o -> companyId.equals(o.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Teklif bulunamadı: " + offerId));
        SalesOfferItem line = offer.getItems().stream().filter(i -> i.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Teklif kalemi bulunamadı: " + lineId));
        line.setShortClosed(close);
        offer.setUpdatedAt(LocalDateTime.now());
        return salesOfferRepository.save(offer);
    }

    // ─────────────────────────── SATIŞ İRSALİYESİ (fatura tarafı) ───────────────────────────

    @Transactional
    public DeliveryNote shortCloseDeliveryNoteLine(Long companyId, Long deliveryNoteId, Long lineId, boolean close) {
        DeliveryNote dn = deliveryNoteRepository.findById(deliveryNoteId)
                .filter(d -> companyId.equals(d.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("İrsaliye bulunamadı: " + deliveryNoteId));
        DeliveryNoteItem line = dn.getItems().stream().filter(i -> i.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("İrsaliye kalemi bulunamadı: " + lineId));
        line.setInvoiceShortClosed(close);
        return deliveryNoteRepository.save(dn);
    }

    private SalesOrder requireOrder(Long companyId, Long orderId) {
        return salesOrderRepository.findById(orderId)
                .filter(o -> companyId.equals(o.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Sipariş bulunamadı: " + orderId));
    }
}
