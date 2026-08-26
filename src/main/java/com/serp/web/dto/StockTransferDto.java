package com.serp.web.dto;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class StockTransferDto {
    private Long id;
    private String transferNumber;
    private LocalDateTime transferDate;
    private Long sourceWarehouseId;
    private Long targetWarehouseId;
    /** Salt-okunur (yalnizca yanitta doldurulur). */
    private String sourceWarehouseName;
    private String targetWarehouseName;
    private String notes;
    private String status;
    private List<StockTransferItemDto> items;
}
