package com.serp.web;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.sales.Invoice;
import com.serp.security.CurrentUser;
import com.serp.service.SalesOrderService;
import com.serp.service.SalesOrderToDeliveryNoteService;
import com.serp.service.SalesOrderToInvoiceService;
import com.serp.web.dto.BulkActionFailureDto;
import com.serp.web.dto.BulkActionResultDto;
import com.serp.web.dto.BulkMergeRequest;
import com.serp.web.dto.OrderConversionRequest;
import com.serp.web.dto.OrderDto;
import com.serp.web.mapper.OfferOrderMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 116 bölüm 5/26/30 - Satış Siparişi REST API (`/api/sales/orders`). */
@RestController
@RequestMapping("/api/sales/orders")
public class SalesOrderController {

    private final SalesOrderService orderService;
    private final SalesOrderToDeliveryNoteService toDeliveryNoteService;
    private final SalesOrderToInvoiceService toInvoiceService;
    private final OfferOrderMapper mapper;
    private final com.serp.service.IdempotencyService idempotencyService;

    public SalesOrderController(
            SalesOrderService orderService,
            SalesOrderToDeliveryNoteService toDeliveryNoteService,
            SalesOrderToInvoiceService toInvoiceService,
            OfferOrderMapper mapper,
            com.serp.service.IdempotencyService idempotencyService) {
        this.orderService = orderService;
        this.toDeliveryNoteService = toDeliveryNoteService;
        this.toInvoiceService = toInvoiceService;
        this.mapper = mapper;
        this.idempotencyService = idempotencyService;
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
    public ResponseEntity<OrderDto> create(
            @RequestBody OrderDto req,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        var u = CurrentUser.get();
        // bkz. PROGRESS madde 131 (test.md GAP-15) - aynı Idempotency-Key ile tekrar → mevcut kayıt.
        var hit = idempotencyService.lookup(u.companyId(), "SALES_ORDER_CREATE", idempotencyKey);
        if (hit.isPresent()) {
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(mapper.toDto(orderService.get(u.companyId(), hit.get())));
        }
        var saved = orderService.create(u.companyId(), u.userId(), mapper.toSalesOrder(req));
        idempotencyService.store(u.companyId(), "SALES_ORDER_CREATE", idempotencyKey, saved.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toDto(saved));
    }

    @PutMapping("/{id}")
    @Transactional
    public OrderDto update(@PathVariable Long id, @RequestBody OrderDto req) {
        return mapper.toDto(orderService.update(CurrentUser.get().companyId(), id, mapper.toSalesOrder(req)));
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
        Invoice inv = toInvoiceService.convert(u.companyId(), u.userId(), id, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", inv.getId(), "number", inv.getInvoiceNumber(), "type", "INVOICE"));
    }

    // bkz. PROGRESS madde 123 bölüm 1 - Sipariş Listesi "Toplu İşlemler" dropdown'ı.

    @PostMapping("/bulk/merge-to-invoice")
    @Transactional
    public ResponseEntity<Map<String, Object>> bulkMergeToInvoice(@RequestBody BulkMergeRequest req) {
        var u = CurrentUser.get();
        Invoice inv = toInvoiceService.convertMany(u.companyId(), u.userId(), req.getIds(), req.getDocumentDate());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", inv.getId(), "number", inv.getInvoiceNumber(), "type", "INVOICE"));
    }

    @PostMapping("/bulk/merge-to-delivery-note")
    @Transactional
    public ResponseEntity<Map<String, Object>> bulkMergeToDeliveryNote(@RequestBody BulkMergeRequest req) {
        var u = CurrentUser.get();
        DeliveryNote dn = toDeliveryNoteService.convertMany(u.companyId(), u.userId(), req.getIds(), req.getDocumentDate());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", dn.getId(), "number", dn.getDeliveryNoteNumber(), "type", "DELIVERY_NOTE"));
    }

    /** DRAFT → PENDING_APPROVAL → APPROVED (tek adımda); PENDING_APPROVAL → APPROVED. Her sipariş
     * bağımsız işlenir, biri başarısız olursa diğerleri etkilenmez (bkz. BulkActionResultDto). */
    @PostMapping("/bulk/approve")
    public BulkActionResultDto bulkApprove(@RequestBody BulkMergeRequest req) {
        List<Long> succeeded = new ArrayList<>();
        List<BulkActionFailureDto> failed = new ArrayList<>();
        for (Long oid : req.getIds() == null ? List.<Long>of() : req.getIds()) {
            try {
                orderService.approveFromAnyState(CurrentUser.get().companyId(), oid);
                succeeded.add(oid);
            } catch (RuntimeException ex) {
                failed.add(new BulkActionFailureDto(oid, ex.getMessage()));
            }
        }
        return new BulkActionResultDto(succeeded, failed);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        orderService.softDelete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
