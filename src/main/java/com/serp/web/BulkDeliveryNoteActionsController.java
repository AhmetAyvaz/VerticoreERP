package com.serp.web;

import com.serp.service.BulkDeliveryNoteActionsService;
import com.serp.web.dto.BulkActionResultDto;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
 * İrsaliye Listesi "Toplu İşlemler". */
@RestController
@RequestMapping("/api/delivery-notes/bulk")
public class BulkDeliveryNoteActionsController {

    private final BulkDeliveryNoteActionsService service;

    public BulkDeliveryNoteActionsController(BulkDeliveryNoteActionsService service) {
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
    public BulkActionResultDto bulkGibStatusQuery(@RequestBody IdsRequest request) {
        return service.bulkGibStatusQuery(request.ids());
    }
}
