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
public class InvoiceDto {
    private Long id;
    private Long companyId;
    private String invoiceNumber;
    private Long customerId;
    private Long warehouseId;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    private String paymentType;
    private String status;
    /** bkz. GÖREV bölüm 7 (madde 46) - {@link com.serp.domain.common.EfaturaStatus}. */
    private String efaturaStatus;
    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    private String source;
    private String carrierCompany;
    private String driverName;
    private String vehiclePlate;
    private String invoiceProfile;
    private String invoiceType;
    private String waybillNumber;
    private String orderNumber;
    private String contractNumber;
    private Long billingAddressId;
    private String currency;
    private String notes;
    /** Yalnizca istek (request) alani - kalici degil. bkz. SalesInvoiceController "Nihai Tuketici". */
    private Boolean retailCustomer;
    private List<InvoiceItemDto> items = new ArrayList<>();
}
