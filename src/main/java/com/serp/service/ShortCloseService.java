package com.serp.service;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SalesOrderRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 1 —
 * KURAL 3: Parçalı Kapama / Kısa Kapama (Short-Close).
 *
 * <p>Bir kalem parçalı sevk/fatura edildiğinde ve kalanı bir daha sevk/fatura edilmeyecekse,
 * kalem (veya belge) "kısa-kapatılır": {@code RemainingQty} 0'a çekilir, sürecin ilerleme
 * durumu %100 kapandı olur.
 *
 * <p>bkz. PROGRESS madde 195 - canlı bulgu (bug-hunting fork'u, 24. tur): sınıf yorumu eskiden
 * "Fiziksel stok ETKİSİ YOKTUR" diyordu ama bu YANLIŞTI - onaylı bir siparişin kalemi henüz sevk
 * edilmemiş miktar kadar {@code qty_reserved}'ı bloke eder (bkz. {@link SalesOrderService#approve}),
 * kısa-kapama bu rezervasyonu HİÇ serbest bırakmıyordu - kalıcı "hayalet rezervasyon" (sipariş
 * "TAMAMLANDI" görünürken stok sonsuza kadar bloke kalıyordu, availableStock kalıcı olarak
 * gerçek durumdan düşük çıkıyordu). Artık kısa-kapama {@code SalesOrderService#cancel}'daki AYNI
 * "remaining = quantity - dispatchedQuantity" simetrisini kullanır; geri açma (reopen) rezervasyonu
 * geri kurar.
 */
@Service
public class ShortCloseService {

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOfferRepository salesOfferRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final SalesOrderService salesOrderService;
    private final ProductRepository productRepository;
    private final KitComponentService kitComponentService;

    public ShortCloseService(SalesOrderRepository salesOrderRepository,
            SalesOfferRepository salesOfferRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            SalesOrderService salesOrderService,
            ProductRepository productRepository,
            KitComponentService kitComponentService) {
        this.salesOrderRepository = salesOrderRepository;
        this.salesOfferRepository = salesOfferRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.salesOrderService = salesOrderService;
        this.productRepository = productRepository;
        this.kitComponentService = kitComponentService;
    }

    // ─────────────────────────── SATIŞ SİPARİŞİ ───────────────────────────

    @Transactional
    public SalesOrder shortCloseOrderLine(Long companyId, Long orderId, Long lineId, boolean close) {
        SalesOrder order = requireOrder(companyId, orderId);
        SalesOrderItem line = order.getItems().stream().filter(i -> i.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Sipariş kalemi bulunamadı: " + lineId));
        applyReservationForShortClose(companyId, order, line, close);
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
                applyReservationForShortClose(companyId, order, line, true);
                line.setShortClosed(true);
            }
        }
        order.setShortClosed(true);
        salesOrderService.recomputeFulfillmentStatus(order);
        order.setUpdatedAt(LocalDateTime.now());
        return salesOrderRepository.save(order);
    }

    /** bkz. PROGRESS madde 195 - {@link SalesOrderService#cancel}'daki AYNI "remaining = quantity -
     * dispatchedQuantity" hesabı: kısa-kapamada henüz sevk edilmemiş kalan miktarın rezervasyonu
     * serbest bırakılır (bir daha sevk edilmeyecek); geri açmada (reopen) AYNI miktar yeniden
     * rezerve edilir. Order henüz hiç onaylanmamışsa (rezervasyon hiç yapılmamışsa) ya da kalem
     * zaten istenen durumdaysa (idempotent - iki kez aynı yöne kısa-kapama/açma) DOKUNULMAZ -
     * aksi halde bu ürünü paylaşan BAŞKA siparişlerin rezervasyonu yanlışlıkla düşürülür/artırılır
     * (qty_reserved ürün bazlı TEK bir sayaçtır, sipariş bazlı değil). */
    private void applyReservationForShortClose(Long companyId, SalesOrder order, SalesOrderItem line, boolean close) {
        boolean hadReservation = order.getStatus() == SalesOrderStatus.APPROVED
                || order.getStatus() == SalesOrderStatus.PARTIALLY_FULFILLED
                || order.getStatus() == SalesOrderStatus.FULFILLED;
        if (!hadReservation || close == line.isShortClosed()) {
            return;
        }
        BigDecimal remaining = nz(line.getQuantity()).subtract(nz(line.getDispatchedQuantity()));
        if (remaining.signum() <= 0) {
            return;
        }
        if (close) {
            kitComponentService.release(line.getProductId(), remaining);
        } else {
            Product product = productRepository.findById(line.getProductId()).orElse(null);
            String label = product != null ? product.getProductName() : ("#" + line.getProductId());
            kitComponentService.reserve(companyId, line.getProductId(), remaining, label);
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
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
