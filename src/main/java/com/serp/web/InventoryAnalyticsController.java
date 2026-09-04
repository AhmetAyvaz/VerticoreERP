package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.InventoryAnalyticsService;
import com.serp.web.dto.report.CurrentStockStatusRowDto;
import com.serp.web.dto.report.ReorderAlertRowDto;
import com.serp.web.dto.report.StockMovementLogRowDto;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
 * RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt. Eski {@code InventoryReportController}
 * (Envanter Değeri/Stok Devir Hızı/Ölü Stok - {@code /valuation}, {@code /turnover},
 * {@code /dead-stock}) TAMAMEN kaldırılıp yerine bu 3 uç nokta getirildi. Route öneki
 * (`/api/inventory/reports`) BİLİNÇLİ olarak AYNI bırakıldı (yalnızca alt yollar değişti) -
 * frontend route'larıyla (`/inventory/reports/...`) simetrik.
 */
@RestController
@RequestMapping("/api/inventory/reports")
public class InventoryAnalyticsController {

    private final InventoryAnalyticsService inventoryAnalyticsService;

    public InventoryAnalyticsController(InventoryAnalyticsService inventoryAnalyticsService) {
        this.inventoryAnalyticsService = inventoryAnalyticsService;
    }

    /** Ekran 1 - Anlık Stok Durumu. */
    @GetMapping("/current-status")
    public List<CurrentStockStatusRowDto> currentStatus() {
        return inventoryAnalyticsService.currentStockStatus(CurrentUser.get().companyId());
    }

    /** Ekran 2 - Kritik Stok Alarmı. */
    @GetMapping("/reorder-alerts")
    public List<ReorderAlertRowDto> reorderAlerts() {
        return inventoryAnalyticsService.reorderAlerts(CurrentUser.get().companyId());
    }

    /**
     * Ekran 3 - Stok Hareket Logu. {@code dateFrom}/{@code dateTo} (YYYY-MM-DD) isteğe
     * bağlıdır - verilmezse tüm geçmiş döner (mevcut "Stok Hareketleri" ekranıyla AYNI
     * davranış).
     *
     * @deprecated bkz. PROGRESS madde 139 - "Stok Hareket Logu" ekranı kaldırıldı; "Bakiye"
     *     kolonu {@code GET /api/inventory/stock-movements}'e (StockMovementController) taşındı.
     *     Bu uç geriye uyumluluk için korunur, yeni UI çağırmaz.
     */
    @Deprecated
    @GetMapping("/audit-trail")
    public List<StockMovementLogRowDto> auditTrail(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {
        Long companyId = CurrentUser.get().companyId();
        LocalDateTime from = dateFrom == null ? null : dateFrom.atStartOfDay();
        LocalDateTime to = dateTo == null ? null : LocalDateTime.of(dateTo, LocalTime.MAX);
        return inventoryAnalyticsService.auditTrail(companyId, from, to);
    }
}
