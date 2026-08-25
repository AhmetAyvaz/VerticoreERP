package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ..." master prompt bölüm 1 (Ekran 3 - Stok
 * Hareket Logu, tasarımı bu görev kapsamında tamamlanmıştır - bkz. PROGRESS.md). Mevcut, İşlemler
 * altındaki "Stok Hareketleri" (`/inventory/transactions`, `StockMovementDto`) ekranından FARKI:
 * (a) {@code runningBalance} - ürün bazında KRONOLOJİK olarak biriken, defter/ledger tarzı bir
 * "hareketten sonraki bakiye" kolonu, (b) sunucu tarafında tarih aralığı filtresi, (c) "Raporlar"
 * altında, salt-okunur bir DENETİM İZİ (audit trail) çerçevesinde konumlandırılmış olması -
 * `stock_movements` tablosunun DEĞİŞTİRİLEMEZLİĞİ (bkz. V46 migration trigger) bu ekranın
 * gösterdiği verinin KALICI/GÜVENİLİR bir kayıt olduğunu garanti eder. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementLogRowDto {
    private Long id;
    private Long productId;
    private String stockCode;
    private String productName;
    private Long warehouseId;
    private String warehouseName;
    private String movementType;
    private Long sourceDocumentId;
    private BigDecimal quantityIn;
    private BigDecimal quantityOut;
    private BigDecimal unitCost;
    private LocalDateTime movementDate;
    /** Bu hareketten SONRA, aynı ürünün kronolojik sırada birikmiş toplam stok bakiyesi
     * (ledger/defter tarzı "running balance" - bkz. sınıf yorumu). */
    private BigDecimal runningBalance;
}
