package com.serp.web;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.sales.Invoice;
import com.serp.security.CurrentUser;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.VanSalesService;
import com.serp.service.VanSalesService.VanSaleLine;
import com.serp.web.dto.VanSaleRequest;
import com.serp.web.mapper.DeliveryNoteMapper;
import com.serp.web.mapper.InvoiceMapper;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS1.11 (Sicak Satis), SS15 madde 4c, SS0.1/SS1/SS4/SS13. */
@RestController
@RequestMapping("/api/sales/van-sales")
public class VanSalesController {

    private static final String SCREEN_KEY = "sales.van_sales.form";

    private final VanSalesService vanSalesService;
    private final InvoiceMapper invoiceMapper;
    private final DeliveryNoteMapper deliveryNoteMapper;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;

    public VanSalesController(
            VanSalesService vanSalesService,
            InvoiceMapper invoiceMapper,
            DeliveryNoteMapper deliveryNoteMapper,
            FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.vanSalesService = vanSalesService;
        this.invoiceMapper = invoiceMapper;
        this.deliveryNoteMapper = deliveryNoteMapper;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    @PostMapping
    public Object createSale(@RequestBody VanSaleRequest request) {
        Long companyId = CurrentUser.get().companyId();
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "vehicle_id", request.getVehicleId() == null ? "" : request.getVehicleId(),
                        "customer_id", request.getCustomerId() == null ? "" : request.getCustomerId()));
        for (VanSaleRequest.Line l : request.getLines()) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    SCREEN_KEY,
                    Map.of(
                            "product_id", l.getProductId() == null ? "" : l.getProductId(),
                            "quantity", l.getQuantity() == null ? "" : l.getQuantity(),
                            "unit_price", l.getUnitPrice() == null ? "" : l.getUnitPrice()));
        }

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
