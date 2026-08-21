package com.serp.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class DeliveryNoteDto {
    private Long id;
    private Long companyId;
    private String direction;
    private String deliveryNoteNumber;
    private String partyType;
    private Long partyId;
    private Long warehouseId;
    private LocalDate deliveryDate;
    private Long shippingAddressId;
    private LocalDateTime actualShipDate;
    private String vehiclePlate;
    private String carrierTaxNumber;
    private String status;
    private String source;
    private List<DeliveryNoteItemDto> items = new ArrayList<>();
}
