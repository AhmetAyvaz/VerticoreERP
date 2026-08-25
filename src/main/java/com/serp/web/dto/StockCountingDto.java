package com.serp.web.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt. */
@Getter
@Setter
public class StockCountingDto {
    private Long id;
    private String countingNumber;
    private Long warehouseId;
    private String warehouseName;
    private String responsibleName;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
    private LocalDateTime approvedAt;
    private List<StockCountingLineDto> lines = new ArrayList<>();
}
