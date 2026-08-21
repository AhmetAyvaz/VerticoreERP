package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PurchaseInvoiceDto {
    private Long id;
    private Long companyId;
    private String invoiceNumber;
    private Long supplierId;
    private Long warehouseId;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    private String status;
    /** bkz. GÖREV bölüm 7 (madde 46) - {@link com.serp.domain.common.EfaturaStatus}. */
    private String efaturaStatus;
    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    private String invoiceProfile;
    private String invoiceType;
    private String waybillNumber;
    private String orderNumber;
    private String contractNumber;
    private String currency;
    private String notes;
    private List<PurchaseInvoiceItemDto> items = new ArrayList<>();
}
