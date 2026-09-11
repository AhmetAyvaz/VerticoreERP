package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.web.dto.SourceDocumentTransferRequest;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 3 —
 * "Belge Çağır" modalının "Seçilen Kalemleri Aktar" orkestrasyonu. Seçili kaynak belge
 * kalemlerini seçili miktarlarla TEK bir hedef belge TASLAĞI oluşturur; mevcut, test edilmiş
 * dönüşüm servislerine (kalem-bazlı overload'larla) delege eder.
 */
@Service
public class SourceDocumentTransferService {

    private final SalesOfferToOrderService offerToOrder;
    private final SalesOrderToDeliveryNoteService orderToDeliveryNote;
    private final SalesOrderToInvoiceService orderToInvoice;
    private final DeliveryNoteToInvoiceService deliveryNoteToInvoice;
    private final PurchaseOrderToDeliveryNoteService purchaseOrderToDeliveryNote;
    private final PurchaseOrderToInvoiceService purchaseOrderToInvoice;

    public SourceDocumentTransferService(SalesOfferToOrderService offerToOrder,
            SalesOrderToDeliveryNoteService orderToDeliveryNote,
            SalesOrderToInvoiceService orderToInvoice,
            DeliveryNoteToInvoiceService deliveryNoteToInvoice,
            PurchaseOrderToDeliveryNoteService purchaseOrderToDeliveryNote,
            PurchaseOrderToInvoiceService purchaseOrderToInvoice) {
        this.offerToOrder = offerToOrder;
        this.orderToDeliveryNote = orderToDeliveryNote;
        this.orderToInvoice = orderToInvoice;
        this.deliveryNoteToInvoice = deliveryNoteToInvoice;
        this.purchaseOrderToDeliveryNote = purchaseOrderToDeliveryNote;
        this.purchaseOrderToInvoice = purchaseOrderToInvoice;
    }

    public record Result(String targetType, Long id, String number) {}

    @Transactional
    public Result transfer(Long companyId, Long userId, SourceDocumentTransferRequest req) {
        if (req.getTargetType() == null) {
            throw new BusinessRuleViolationException("Hedef belge tipi zorunludur.");
        }
        if (req.getSelections() == null || req.getSelections().isEmpty()) {
            throw new BusinessRuleViolationException("Aktarılacak en az bir kaynak belge seçiniz.");
        }
        long distinctSourceTypes = req.getSelections().stream()
                .map(SourceDocumentTransferRequest.Selection::getSourceType).distinct().count();
        if (distinctSourceTypes > 1) {
            throw new BusinessRuleViolationException(
                    "Tek aktarımda yalnızca aynı türde kaynak belgeler birleştirilebilir (İrsaliye VEYA Sipariş).");
        }
        String sourceType = req.getSelections().get(0).getSourceType();
        List<Long> docIds = req.getSelections().stream()
                .map(SourceDocumentTransferRequest.Selection::getDocumentId).distinct().toList();
        Map<Long, BigDecimal> lineQty = lineQuantities(req);
        Direction direction = req.getDirection() == null ? Direction.SALES : req.getDirection();

        if (direction == Direction.PURCHASE) {
            return switch (req.getTargetType()) {
                case ORDER -> throw new BusinessRuleViolationException(
                        "Satın alma tarafında bu hedef belge tipi desteklenmiyor.");
                case DELIVERY_NOTE -> {
                    var dn = purchaseOrderToDeliveryNote.convertMany(companyId, userId, docIds, req.getDocumentDate(), lineQty);
                    yield new Result("DELIVERY_NOTE", dn.getId(), dn.getDeliveryNoteNumber());
                }
                case INVOICE -> {
                    if ("DELIVERY_NOTE".equals(sourceType)) {
                        var inv = deliveryNoteToInvoice.convertToPurchaseInvoice(docIds, req.getDocumentDate(), lineQty);
                        yield new Result("INVOICE", inv.getId(), inv.getInvoiceNumber());
                    }
                    var inv = purchaseOrderToInvoice.convertMany(companyId, userId, docIds, req.getDocumentDate(), lineQty);
                    yield new Result("INVOICE", inv.getId(), inv.getInvoiceNumber());
                }
            };
        }

        return switch (req.getTargetType()) {
            case ORDER -> {
                var order = offerToOrder.convertLines(companyId, userId, lineQty, req.getWarehouseId());
                yield new Result("ORDER", order.getId(), order.getOrderNumber());
            }
            case DELIVERY_NOTE -> {
                var dn = orderToDeliveryNote.convertMany(companyId, userId, docIds, req.getDocumentDate(), lineQty);
                yield new Result("DELIVERY_NOTE", dn.getId(), dn.getDeliveryNoteNumber());
            }
            case INVOICE -> {
                if ("DELIVERY_NOTE".equals(sourceType)) {
                    var inv = deliveryNoteToInvoice.convertToSalesInvoice(docIds, req.getDocumentDate(), lineQty);
                    yield new Result("INVOICE", inv.getId(), inv.getInvoiceNumber());
                }
                var inv = orderToInvoice.convertMany(companyId, userId, docIds, req.getDocumentDate(), lineQty);
                yield new Result("INVOICE", inv.getId(), inv.getInvoiceNumber());
            }
        };
    }

    private static Map<Long, BigDecimal> lineQuantities(SourceDocumentTransferRequest req) {
        Map<Long, BigDecimal> m = new LinkedHashMap<>();
        for (var sel : req.getSelections()) {
            if (sel.getLines() == null) {
                continue;
            }
            for (var l : sel.getLines()) {
                if (l.getSourceLineId() != null && l.getQuantity() != null && l.getQuantity().signum() > 0) {
                    m.merge(l.getSourceLineId(), l.getQuantity(), BigDecimal::add);
                }
            }
        }
        if (m.isEmpty()) {
            throw new BusinessRuleViolationException("Aktarılacak en az bir kalem/miktar seçiniz.");
        }
        return m;
    }
}
