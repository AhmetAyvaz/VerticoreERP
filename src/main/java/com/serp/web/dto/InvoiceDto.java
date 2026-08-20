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
    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    private String source;
    private String carrierCompany;
    private String driverName;
    private String vehiclePlate;
    private List<InvoiceItemDto> items = new ArrayList<>();
}
