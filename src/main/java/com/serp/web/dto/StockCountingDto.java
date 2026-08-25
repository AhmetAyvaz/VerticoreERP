package com.serp.web.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt. */
@Getter
@Setter
public class StockCountingDto {
    private Long id;
    private String countingNumber;
    private Long warehouseId;
    private String warehouseName;
    private String responsibleName;
    private String description;
    private Boolean isBlindCounting;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
    private LocalDateTime approvedAt;
    /** bkz. GÖREV bölüm 1 "Katılan Personeller (Badges)" - okutan HERKESİN adı. */
    private List<String> participantNames = new ArrayList<>();
    /** bkz. GÖREV bölüm 1 "Toplam Miktar" - tüm ürünlerin konsolide toplamı. */
    private java.math.BigDecimal totalQuantity;
    private List<StockCountingLineDto> lines = new ArrayList<>();
    /** bkz. GÖREV bölüm 3 "Personel Detayı" - yalnızca diff-analysis (Sayfa 3) tarafından
     * kullanılır, salt-okunur (ekleme/güncelleme isteklerinde YOK SAYILIR). */
    private List<StockCountingParticipantItemDto> participantBreakdown = new ArrayList<>();
}
