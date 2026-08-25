package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. StockCounting.java sınıf yorumu - bir sayım oturumundaki tek bir ürün satırı. {@link
 * #systemQuantity} yalnızca sayım COMPLETED olduğunda (dondurulduğunda) doldurulur - bkz. V51
 * migration yorumu ("neden ayrı bir stock_snapshots tablosu DEĞİL"). */
@Entity
@Table(name = "stock_counting_lines")
@Getter
@Setter
@NoArgsConstructor
public class StockCountingLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "stock_counting_id", nullable = false)
    private Long stockCountingId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(length = 50)
    private String barcode;

    @Column(name = "counted_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal countedQuantity = BigDecimal.ZERO;

    /** bkz. sınıf yorumu - "Kör Sayım İzolasyonu": Sayfa 1 (Scanner) API yanıtlarında bu alan
     * KESİNLİKLE dönülmez (bkz. StockCountingController#toDto'nun `includeSystemQuantity`
     * parametresi) - yalnızca sayım COMPLETED olduktan sonra, Sayfa 2 (diff-analysis) yanıtında
     * görünür. */
    @Column(name = "system_quantity", precision = 18, scale = 3)
    private BigDecimal systemQuantity;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
