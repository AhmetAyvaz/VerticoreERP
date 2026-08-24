package com.serp.web;

import com.serp.service.BulkInvoiceActionsService;
import com.serp.web.dto.BulkActionResultDto;
import com.serp.web.dto.BulkPaymentRequestDto;
import com.serp.web.dto.PaymentDto;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
 * Fatura Listesi "Toplu İşlemler". */
@RestController
@RequestMapping("/api/sales/invoices/bulk")
public class BulkInvoiceActionsController {

    private final BulkInvoiceActionsService service;

    public BulkInvoiceActionsController(BulkInvoiceActionsService service) {
        this.service = service;
    }

    public record IdsRequest(List<Long> ids) {}

    @PostMapping("/approve")
    public BulkActionResultDto bulkApprove(@RequestBody IdsRequest request) {
        return service.bulkApprove(request.ids());
    }

    @PostMapping("/send-to-gib")
    public BulkActionResultDto bulkSendToGib(@RequestBody IdsRequest request) {
        return service.bulkSendToGib(request.ids());
    }

    @PostMapping("/cancel")
    public BulkActionResultDto bulkCancel(@RequestBody IdsRequest request) {
        return service.bulkCancel(request.ids());
    }

    @PostMapping("/gib-status")
    public List<BulkInvoiceActionsService.InvoiceGibStatusDto> bulkGibStatus(@RequestBody IdsRequest request) {
        return service.bulkGibStatus(request.ids());
    }

    @PostMapping("/payment")
    public Map<String, Object> bulkPayment(
            @RequestBody BulkPaymentRequestDto request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        List<PaymentDto> created = service.bulkPayment(request, idempotencyKey);
        return Map.of("payments", created, "count", created.size());
    }
}
