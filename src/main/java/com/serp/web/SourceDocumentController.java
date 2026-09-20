package com.serp.web;

import com.serp.domain.common.Direction;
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
 *
 * <p>bkz. test.md ALS-06 (madde 242 FAZ 4) - eskiden burada bir {@code POST /transfer} ucu da
 * vardı ({@code SourceDocumentTransferService}); frontend'in "Belge Çağır" modalı (BelgeCagirModal.tsx)
 * artık backend'de belge OLUŞTURMUYOR, gerçek "Belge Çağır" akışı doğrudan
 * SalesInvoiceController/PurchaseOrderToInvoiceService/DeliveryNoteToInvoiceService üzerinden
 * çalışıyor - bu uç hiçbir yerden çağrılmayan ölü koddu, servisiyle birlikte kaldırıldı.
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
            @RequestParam(required = false) String currency,
            // bkz. PROGRESS madde 161 FAZ 1 - satın alma paritesi; verilmezse SALES (geriye
            // dönük uyum), PURCHASE'da customerId parametresi tedarikçi id'si olarak kullanılır.
            @RequestParam(required = false) Direction direction) {
        return service.available(CurrentUser.get().companyId(), targetType, customerId, currency, direction);
    }
}
