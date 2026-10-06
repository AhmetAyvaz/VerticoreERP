package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class StockMovementDto {
    private Long id;
    private Long productId;
    private Long warehouseId;
    private String movementType;
    private Long sourceDocumentId;
    private BigDecimal quantityIn;
    private BigDecimal quantityOut;
    private BigDecimal unitCost;
    private LocalDateTime movementDate;

    /** bkz. "KONSOLİDE HAREKET MODÜLLERİ REFACTORING" master prompt bölüm 2.C (Stok Hareketleri)
     * - salt-okunur, sunucu tarafında çözülen görüntüleme alanları (InventoryTransactionsPage'in
     * "Stok Kodu & Ürün Adı"/"Kaynak-Hedef Depo-Cari"/"İlgili Belge No" kolonları). */
    private String productStockCode;

    private String productName;
    private String unit;
    private String warehouseName;

    /** movementType'a göre çözülen ilgili evrak numarası (Fatura/İrsaliye/İade/Sayım fiş no) -
     * çözümlenemeyen türlerde (ACILIS/MANUEL/TRANSFER/ARAC_*) null kalır. */
    private String relatedDocumentNumber;

    /** İlgili evraktan çözülen cari unvanı (Müşteri/Tedarikçi) - cari içermeyen hareketlerde
     * (ACILIS/SAYIM/MANUEL/TRANSFER) null kalır. */
    private String partyName;

    /** bkz. PROGRESS madde 139 - eski "Stok Hareket Logu" ekranından taşındı: ürün bazında,
     * kronolojik sırada biriken (giriş - çıkış) bakiye. */
    private BigDecimal runningBalance;
    /** Salt-okunur: hareketin satış kanalı (B2B | B2C | POS | SALES_ORDER); siparişe bağlanamayan hareketlerde boş. */
    private String sourceChannel;
}
