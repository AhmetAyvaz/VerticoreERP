package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 179 - canlı bulgu: sayım OLUŞTURULDUĞU anki depo bakiyesini (ürün başına)
 * bir kez dondurur - {@link com.serp.service.StockCountingService#approve} fark hesaplamasında
 * bunu kullanır (complete() anındaki CANLI bakiyeyi DEĞİL - sayım ile complete() arasında geçen
 * sürede gerçek bir hareket olursa fark YÖN DAHİL yanlış çıkabiliyordu). {@link
 * StockCountingSnapshot} (complete() anında dondurulan, salt-okunur GÖSTERİM amaçlı) ile
 * KARIŞTIRILMASIN - ayrı, tamamlayıcı bir kavram. */
@Entity
@Table(name = "stock_counting_opening_balances")
@Getter
@Setter
@NoArgsConstructor
public class StockCountingOpeningBalance {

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

    @Column(name = "captured_at")
    private LocalDateTime capturedAt;
}
