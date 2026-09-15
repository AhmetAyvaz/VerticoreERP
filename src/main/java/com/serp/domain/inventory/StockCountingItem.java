package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. StockCounting.java sınıf yorumu ve V52 migration yorumu - "Eşzamanlı Sayım &
 * Konsolidasyon (Multi-User Guard)". EK SATIR-ONLY (append-only) bir tarama/düzeltme günlüğü:
 * her okutma, +1/-1 ayarlaması veya satır sıfırlama KENDİ satırını ekler, HİÇBİR satır
 * GÜNCELLENMEZ. Bir ürünün konsolide toplam sayılan miktarı {@code
 * SUM(quantity) WHERE stock_counting_id=X AND product_id=Y}dir - bu tablonun kendisi bunu
 * SAKLAMAZ, her okumada TÜRETİLİR (bkz. StockCountingItemRepository).
 */
@Entity
@Table(name = "stock_counting_items")
@Getter
@Setter
@NoArgsConstructor
public class StockCountingItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "stock_counting_id", nullable = false)
    private Long stockCountingId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(length = 50)
    private String barcode;

    /** bkz. sınıf yorumu - pozitif (okutma/+1) veya negatif (-1/satır sıfırlama) olabilir. */
    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    @Column(name = "scanned_at")
    private LocalDateTime scannedAt;

    /** bkz. PROGRESS madde 200 (Bug 3) - bu olayın YAKALANDIĞI anda depodaki GERÇEK sistem
     * bakiyesi (StockMovementRepository#sumBalanceByWarehouseAndProduct); approve()'daki fark
     * hesaplaması artık ürün başına, TEK global sayım-başlangıcı dondurmasi yerine, EN SON
     * olayın burada taşıdığı değeri referans alır - bu migration'dan ÖNCE başlamış sayımların
     * eski satırlarında NULL kalır (approve() bu durumda eski opening-balance davranışına düşer). */
    @Column(name = "system_quantity_at_event", precision = 18, scale = 3)
    private BigDecimal systemQuantityAtEvent;
}
