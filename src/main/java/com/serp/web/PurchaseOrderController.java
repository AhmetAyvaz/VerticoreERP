package com.serp.web;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.security.CurrentUser;
import com.serp.service.PurchaseOrderService;
import com.serp.service.PurchaseOrderToDeliveryNoteService;
import com.serp.service.PurchaseOrderToInvoiceService;
import com.serp.web.dto.OrderConversionRequest;
import com.serp.web.dto.OrderDto;
import com.serp.web.mapper.OfferOrderMapper;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 116 bölüm 17/19/26 - Satın Alma Siparişi REST API (`/api/purchases/orders`). */
@RestController
@RequestMapping("/api/purchases/orders")
public class PurchaseOrderController {

    private final PurchaseOrderService orderService;
    private final PurchaseOrderToDeliveryNoteService toDeliveryNoteService;
    private final PurchaseOrderToInvoiceService toInvoiceService;
    private final OfferOrderMapper mapper;

    public PurchaseOrderController(
            PurchaseOrderService orderService,
            PurchaseOrderToDeliveryNoteService toDeliveryNoteService,
            PurchaseOrderToInvoiceService toInvoiceService,
            OfferOrderMapper mapper) {
        this.orderService = orderService;
        this.toDeliveryNoteService = toDeliveryNoteService;
        this.toInvoiceService = toInvoiceService;
        this.mapper = mapper;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<OrderDto> list() {
        return orderService.list(CurrentUser.get().companyId()).stream().map(mapper::toDto).toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public OrderDto get(@PathVariable Long id) {
        return mapper.toDto(orderService.get(CurrentUser.get().companyId(), id));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<OrderDto> create(@RequestBody OrderDto req) {
        var u = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toDto(orderService.create(u.companyId(), u.userId(), mapper.toPurchaseOrder(req))));
    }

    @PutMapping("/{id}")
    @Transactional
    public OrderDto update(@PathVariable Long id, @RequestBody OrderDto req) {
        return mapper.toDto(orderService.update(CurrentUser.get().companyId(), id, mapper.toPurchaseOrder(req)));
    }

    @PostMapping("/{id}/submit-for-approval")
    @Transactional
    public OrderDto submit(@PathVariable Long id) {
        return mapper.toDto(orderService.submitForApproval(CurrentUser.get().companyId(), id));
    }

    @PostMapping("/{id}/approve")
    @Transactional
    public OrderDto approve(@PathVariable Long id) {
        return mapper.toDto(orderService.approve(CurrentUser.get().companyId(), id));
    }

    @PostMapping("/{id}/reject-approval")
    @Transactional
    public OrderDto rejectApproval(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String reason = body == null ? null : body.get("reason");
        return mapper.toDto(orderService.rejectApproval(CurrentUser.get().companyId(), id, reason));
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public OrderDto cancel(@PathVariable Long id) {
        return mapper.toDto(orderService.cancel(CurrentUser.get().companyId(), id));
    }

    @PostMapping("/{id}/convert-to-delivery-note")
    @Transactional
    public ResponseEntity<Map<String, Object>> convertToDeliveryNote(
            @PathVariable Long id, @RequestBody(required = false) OrderConversionRequest request) {
        var u = CurrentUser.get();
        DeliveryNote dn = toDeliveryNoteService.convert(u.companyId(), u.userId(), id, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", dn.getId(), "number", dn.getDeliveryNoteNumber(), "type", "DELIVERY_NOTE"));
    }

    @PostMapping("/{id}/convert-to-invoice")
    @Transactional
    public ResponseEntity<Map<String, Object>> convertToInvoice(
            @PathVariable Long id, @RequestBody(required = false) OrderConversionRequest request) {
        var u = CurrentUser.get();
        PurchaseInvoice inv = toInvoiceService.convert(u.companyId(), u.userId(), id, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", inv.getId(), "number", inv.getInvoiceNumber(), "type", "PURCHASE_INVOICE"));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        orderService.softDelete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
