package com.serp.web;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.sales.Invoice;
import com.serp.security.CurrentUser;
import com.serp.service.VanSalesService;
import com.serp.service.VanSalesService.VanSaleLine;
import com.serp.web.dto.VanSaleRequest;
import com.serp.web.mapper.DeliveryNoteMapper;
import com.serp.web.mapper.InvoiceMapper;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS1.11 (Sicak Satis), SS15 madde 4c. */
@RestController
@RequestMapping("/api/sales/van-sales")
public class VanSalesController {

    private final VanSalesService vanSalesService;
    private final InvoiceMapper invoiceMapper;
    private final DeliveryNoteMapper deliveryNoteMapper;

    public VanSalesController(
            VanSalesService vanSalesService, InvoiceMapper invoiceMapper, DeliveryNoteMapper deliveryNoteMapper) {
        this.vanSalesService = vanSalesService;
        this.invoiceMapper = invoiceMapper;
        this.deliveryNoteMapper = deliveryNoteMapper;
    }

    @PostMapping
    public Object createSale(@RequestBody VanSaleRequest request) {
        List<VanSaleLine> lines = request.getLines().stream()
                .map(l -> new VanSaleLine(l.getProductId(), l.getQuantity(), l.getUnitPrice(), l.getVatRate()))
                .toList();
        Object result = vanSalesService.createSale(
                request.getVehicleId(), request.getCustomerId(), lines, CurrentUser.get().userId());
        if (result instanceof Invoice invoice) {
            return invoiceMapper.toDto(invoice);
        }
        return deliveryNoteMapper.toDto((DeliveryNote) result);
    }
}
