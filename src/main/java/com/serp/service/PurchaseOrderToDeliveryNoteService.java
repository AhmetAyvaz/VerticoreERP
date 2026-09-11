package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderDeliveryNote;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.PurchaseOrderDeliveryNoteRepository;
import com.serp.web.dto.OrderConversionRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 116 bölüm 18/21 - Onaylı Satın Alma Siparişi → (Mal Kabul) İrsaliye
 * TASLAĞI. İrsaliye ONAYLANDIĞINDA {@code current_stock += }, {@code qty_on_way -= } ve
 * {@code received_quantity += } ({@link OrderFulfillmentService}). Alınabilecek miktar:
 * {@code received <= quantity - received_quantity}.
 */
@Service
public class PurchaseOrderToDeliveryNoteService {

    private final PurchaseOrderService purchaseOrderService;
    private final DeliveryNoteService deliveryNoteService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final PurchaseOrderDeliveryNoteRepository orderDeliveryNoteRepository;

    public PurchaseOrderToDeliveryNoteService(
            PurchaseOrderService purchaseOrderService,
            DeliveryNoteService deliveryNoteService,
            DocumentNumberGenerator documentNumberGenerator,
            PurchaseOrderDeliveryNoteRepository orderDeliveryNoteRepository) {
        this.purchaseOrderService = purchaseOrderService;
        this.deliveryNoteService = deliveryNoteService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.orderDeliveryNoteRepository = orderDeliveryNoteRepository;
    }

    @Transactional
    public DeliveryNote convert(Long companyId, Long userId, Long orderId, OrderConversionRequest request) {
        PurchaseOrder order = purchaseOrderService.get(companyId, orderId);
        if (order.getStatus() != PurchaseOrderStatus.APPROVED
                && order.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
            throw new BusinessRuleViolationException(
                    "Yalnızca ONAYLI (veya kısmen mal kabul edilmiş) sipariş İrsaliyeye dönüştürülebilir (mevcut: "
                            + order.getStatus() + ").");
        }

        Map<Long, BigDecimal> requested = requestedQuantities(request);

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(companyId);
        dn.setDirection(Direction.PURCHASE);
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(order.getSupplierId());
        dn.setWarehouseId(order.getWarehouseId());
        dn.setDeliveryDate(request != null && request.getDocumentDate() != null
                ? request.getDocumentDate()
                : LocalDate.now());
        dn.setCreatedBy(userId);
        dn.setDeliveryNoteNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.PURCHASE_DELIVERY_NOTE, null, "GIRS", "PURCHASE_DELIVERY_NOTE"));

        boolean anyLine = false;
        for (PurchaseOrderItem oi : order.getItems()) {
            BigDecimal remaining = oi.getRemainingReceiveQuantity();
            if (remaining.signum() <= 0) {
                continue;
            }
            BigDecimal qty = requested.isEmpty() ? remaining : requested.getOrDefault(oi.getId(), BigDecimal.ZERO);
            if (qty.signum() <= 0) {
                continue;
            }
            if (qty.compareTo(remaining) > 0) {
                throw new BusinessRuleViolationException(
                        "Mal kabul miktarı kalan sipariş miktarını aşamaz. Kalan: " + strip(remaining)
                                + ", Talep: " + strip(qty) + " (kalem #" + oi.getId() + ").");
            }
            DeliveryNoteItem line = new DeliveryNoteItem();
            line.setProductId(oi.getProductId());
            line.setQuantity(qty);
            line.setUnitPrice(oi.getUnitPrice());
            line.setUnitMultiplier(BigDecimal.ONE);
            line.setSourceOrderItemId(oi.getId());
            line.setDeliveryNote(dn);
            dn.getItems().add(line);
            anyLine = true;
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Mal kabul edilecek kalan kalem yok (sipariş tamamen alınmış).");
        }

        DeliveryNote saved = deliveryNoteService.create(dn);
        orderDeliveryNoteRepository.save(new PurchaseOrderDeliveryNote(order.getId(), saved.getId()));
        return saved;
    }

    /** bkz. PROGRESS madde 123 bölüm 1 - Satın Alma Sipariş Listesi "Toplu İşlemler > Tek İrsaliyede
     * Birleştir". Aynı tedarikçi + aynı depoya ait birden çok ONAYLI siparişin mal kabul edilmemiş
     * kalan kalemlerini TEK (Mal Kabul) İrsaliye TASLAĞInda toplar; her sipariş için join satırı kurulur. */
    @Transactional
    public DeliveryNote convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate deliveryDate) {
        return convertMany(companyId, userId, orderIds, deliveryDate, java.util.Map.of());
    }

    /**
     * bkz. PROGRESS madde 161 FAZ 1 ("Belge Çağır" satın alma paritesi) —
     * {@link SalesOrderToDeliveryNoteService#convertMany(Long, Long, java.util.List, LocalDate, Map)}
     * ile simetrik: çoklu sipariş + kalem-bazlı miktarla tek (Mal Kabul) irsaliyede birleştirme.
     * {@code lineQuantities} (sipariş kalemi id → mal kabul miktarı) boşsa her kalemin TÜM kalan
     * miktarı; doluysa yalnızca haritadaki kalemler (kalanı AŞAMAZ).
     */
    @Transactional
    public DeliveryNote convertMany(Long companyId, Long userId, java.util.List<Long> orderIds, LocalDate deliveryDate,
            Map<Long, BigDecimal> lineQuantities) {
        if (orderIds == null || orderIds.isEmpty()) {
            throw new BusinessRuleViolationException("Birleştirilecek en az bir sipariş seçiniz.");
        }
        Map<Long, BigDecimal> lineQty = lineQuantities == null ? Map.of() : lineQuantities;
        java.util.List<PurchaseOrder> orders =
                orderIds.stream().distinct().map(oid -> purchaseOrderService.get(companyId, oid)).toList();
        for (PurchaseOrder o : orders) {
            if (o.getStatus() != PurchaseOrderStatus.APPROVED && o.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
                throw new BusinessRuleViolationException(
                        "Yalnızca ONAYLI (veya kısmen mal kabul edilmiş) siparişler irsaliyede birleştirilebilir ("
                                + o.getOrderNumber() + ": " + o.getStatus() + ").");
            }
        }
        if (orders.stream().map(PurchaseOrder::getSupplierId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı carilere ait siparişler tek bir irsaliye veya faturada birleştirilemez!");
        }
        if (orders.stream().map(PurchaseOrder::getWarehouseId).distinct().count() > 1) {
            throw new BusinessRuleViolationException(
                    "Farklı depolara ait siparişler tek bir irsaliyede birleştirilemez!");
        }

        PurchaseOrder first = orders.get(0);
        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(companyId);
        dn.setDirection(Direction.PURCHASE);
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(first.getSupplierId());
        dn.setWarehouseId(first.getWarehouseId());
        dn.setDeliveryDate(deliveryDate != null ? deliveryDate : LocalDate.now());
        dn.setCreatedBy(userId);
        dn.setDeliveryNoteNumber(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.PURCHASE_DELIVERY_NOTE, null, "GIRS", "PURCHASE_DELIVERY_NOTE"));

        boolean anyLine = false;
        for (PurchaseOrder order : orders) {
            for (PurchaseOrderItem oi : order.getItems()) {
                BigDecimal remaining = oi.getRemainingReceiveQuantity();
                if (remaining.signum() <= 0) {
                    continue;
                }
                BigDecimal qty = lineQty.isEmpty() ? remaining : lineQty.getOrDefault(oi.getId(), BigDecimal.ZERO);
                if (qty.signum() <= 0) {
                    continue;
                }
                if (qty.compareTo(remaining) > 0) {
                    throw new BusinessRuleViolationException(
                            "Mal kabul miktarı kalan sipariş miktarını aşamaz (kalem #" + oi.getId() + ").");
                }
                DeliveryNoteItem line = new DeliveryNoteItem();
                line.setProductId(oi.getProductId());
                line.setQuantity(qty);
                line.setUnitPrice(oi.getUnitPrice());
                line.setUnitMultiplier(BigDecimal.ONE);
                line.setSourceOrderItemId(oi.getId());
                line.setDeliveryNote(dn);
                dn.getItems().add(line);
                anyLine = true;
            }
        }
        if (!anyLine) {
            throw new BusinessRuleViolationException("Mal kabul edilecek kalan kalem yok (siparişler tamamen alınmış).");
        }

        DeliveryNote saved = deliveryNoteService.create(dn);
        for (PurchaseOrder order : orders) {
            orderDeliveryNoteRepository.save(new PurchaseOrderDeliveryNote(order.getId(), saved.getId()));
        }
        return saved;
    }

    private static Map<Long, BigDecimal> requestedQuantities(OrderConversionRequest request) {
        Map<Long, BigDecimal> map = new HashMap<>();
        if (request != null && request.getLines() != null) {
            for (OrderConversionRequest.Line l : request.getLines()) {
                if (l.getOrderItemId() != null && l.getQuantity() != null) {
                    map.merge(l.getOrderItemId(), l.getQuantity(), BigDecimal::add);
                }
            }
        }
        return map;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String strip(BigDecimal v) {
        return nz(v).stripTrailingZeros().toPlainString();
    }
}
