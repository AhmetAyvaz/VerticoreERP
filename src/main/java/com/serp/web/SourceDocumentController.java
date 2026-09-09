package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.SourceDocumentService;
import com.serp.service.SourceDocumentService.TargetType;
import com.serp.web.dto.SourceDocumentDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 2 —
 * "Belge Çağır" modalının kaynak listesi. {@code targetType} = ORDER | DELIVERY_NOTE | INVOICE.
 */
@RestController
@RequestMapping("/api/sales/source-documents")
public class SourceDocumentController {

    private final SourceDocumentService service;

    public SourceDocumentController(SourceDocumentService service) {
        this.service = service;
    }

    @GetMapping
    public List<SourceDocumentDto.Group> available(
            @RequestParam TargetType targetType,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) String currency) {
        return service.available(CurrentUser.get().companyId(), targetType, customerId, currency);
    }
}
