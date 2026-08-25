package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. StockCounting.java sınıf yorumu ve V52 migration yorumu - "Snapshot ve Dondurma
 * Mimarisi". `[⚡ Sayımı Tamamla]` anında, o sayımda o ana kadar okutulmuş HER ürün için BİR
 * KEZ yazılır ve BİR DAHA DEĞİŞMEZ (kilitli) - bkz. StockCountingService#complete. */
@Entity
@Table(name = "stock_counting_snapshots")
@Getter
@Setter
@NoArgsConstructor
public class StockCountingSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "stock_counting_id", nullable = false)
    private Long stockCountingId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "system_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal systemQuantity;

    @Column(name = "frozen_at")
    private LocalDateTime frozenAt;
}
