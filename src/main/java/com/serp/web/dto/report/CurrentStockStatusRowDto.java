package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ..." master prompt bölüm 3 (Ekran 1 - Anlık
 * Stok Durumu). {@code qtyAvailable}/{@code totalValue} türetilmiş (computed) alanlardır - DB'de
 * ayrı bir kolon olarak SAKLANMAZ, her sorguda yeniden hesaplanır. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CurrentStockStatusRowDto {
    private Long productId;
    private String stockCode;
    private String productName;
    private String unit;
    /** bkz. "STOK RAPORLARI UI/UX VE REFACTORING GELİŞTİRMESİ" master prompt bölüm 2.A - Kategori
     * filtresi için (Product.categoryId, filtre client-side uygulanır). */
    private Long categoryId;
    private Long warehouseId;
    private String warehouseName;
    /** qty_physical - depodaki fiziki/gerçek miktar (bkz. {@code Product.currentStock}). */
    private BigDecimal qtyPhysical;
    /** qty_reserved - bkz. InvoiceRepository#findOpenDraftsForReservationReport javadoc'u. */
    private BigDecimal qtyReserved;
    /** qty_available = qty_physical - qty_reserved (computed). */
    private BigDecimal qtyAvailable;
    /** cost_avg - bkz. PROGRESS.md madde 76 (Product.purchasePrice, bu ERP'deki "Ağırlıklı
     * Ortalama Maliyet"in en yakın gerçek karşılığı olarak ZATEN belgelenmiş/kurulmuş). */
    private BigDecimal costAvg;
    /** total_value = qty_available * cost_avg (computed). */
    private BigDecimal totalValue;
}
