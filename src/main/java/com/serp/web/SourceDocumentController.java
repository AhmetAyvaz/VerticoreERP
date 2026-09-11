package com.serp.web;

import com.serp.domain.common.Direction;
import com.serp.security.CurrentUser;
import com.serp.service.SourceDocumentService;
import com.serp.service.SourceDocumentService.TargetType;
import com.serp.service.SourceDocumentTransferService;
import com.serp.web.dto.SourceDocumentDto;
import com.serp.web.dto.SourceDocumentTransferRequest;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final SourceDocumentTransferService transferService;

    public SourceDocumentController(SourceDocumentService service,
            SourceDocumentTransferService transferService) {
        this.service = service;
        this.transferService = transferService;
    }

    @GetMapping
    public List<SourceDocumentDto.Group> available(
            @RequestParam TargetType targetType,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) String currency,
            // bkz. PROGRESS madde 161 FAZ 1 - satın alma paritesi; verilmezse SALES (geriye
            // dönük uyum), PURCHASE'da customerId parametresi tedarikçi id'si olarak kullanılır.
            @RequestParam(required = false) Direction direction) {
        return service.available(CurrentUser.get().companyId(), targetType, customerId, currency, direction);
    }

    /** bkz. PROGRESS madde 155 FAZ 3 - "Seçilen Kalemleri Aktar" → tek hedef belge TASLAĞI oluşturur. */
    @PostMapping("/transfer")
    @Transactional
    public SourceDocumentTransferService.Result transfer(@RequestBody SourceDocumentTransferRequest req) {
        var u = CurrentUser.get();
        return transferService.transfer(u.companyId(), u.userId(), req);
    }
}
