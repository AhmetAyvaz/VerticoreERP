package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ..." master prompt bölüm 4 (Ekran 2 -
 * Kritik Stok Alarmı). Yalnızca {@code qtyAvailable <= minLimit AND minLimit > 0} olan ürünler
 * (bkz. InventoryAnalyticsService alarm filtresi) döner. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ReorderAlertRowDto {
    private Long productId;
    private String stockCode;
    private String productName;
    private String unit;
    /** bkz. "STOK RAPORLARI UI/UX VE REFACTORING GELİŞTİRMESİ" master prompt bölüm 2.B - Depo
     * filtresi ve "Kritik Depo Sayısı" KPI'ı için (Product.defaultWarehouseId). */
    private Long warehouseId;
    private String warehouseName;
    private BigDecimal qtyPhysical;
    private BigDecimal qtyReserved;
    private BigDecimal qtyAvailable;
    /** min_limit - bkz. {@code Product.criticalStockLevel} (madde 40'tan beri var olan,
     * kullanıcı tanımlı kritik stok eşiği - GÖREV'in "min_limit" alanının bu ERP'deki gerçek
     * karşılığı, yeni bir kolon EKLENMEDİ). */
    private BigDecimal minLimit;
    /** qty_on_way - bkz. PurchaseInvoiceRepository#findOpenForOnTheWayReport javadoc'u. */
    private BigDecimal qtyOnWay;
    /** Ek, GÖREV'in şemasında olmayan ama sıralama/önceliklendirme için pratik bir alan:
     * minLimit - qtyAvailable (ne kadar altında kaldığı - büyüdükçe aciliyet artar). */
    private BigDecimal shortageQty;
    /** bkz. PROGRESS madde 135 ([TC-DEPO-013]) - önerilen sipariş miktarı: (maxStockLevel ya da
     * 2×minLimit) − qtyAvailable − qtyOnWay, MOQ'ye yukarı yuvarlanmış. */
    private BigDecimal suggestedOrderQty;
    private Integer leadTimeDays;
    private Long preferredSupplierId;
}
