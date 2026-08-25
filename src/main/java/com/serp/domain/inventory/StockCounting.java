package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt. Sayfa 1 (`/stock/counting/
 * scanner`, saha operatörü) ve Sayfa 2 (`/stock/counting/diff-analysis`, yönetici onayı) AYNI
 * sayım oturumunu paylaşır - rotaların İKİSİ de sabit (id İÇERMEZ), bu yüzden "aktif sayım"
 * kavramı şirket başına TEK bir DRAFT/COMPLETED kayıtla modellenir (bkz.
 * StockCountingService#getOrCreateActiveDraft/#getPendingApproval - frontend hiçbir zaman bir
 * sayım id'si URL'e taşımaz, backend "en son DRAFT" / "en son COMPLETED" kaydını çözer).
 *
 * <p>"Snapshot ve Dondurma Mimarisi" - {@link #status} DRAFT'tan COMPLETED'a geçtiği AN
 * ({@link StockCountingLine#getSystemQuantity()}) dondurulur ve BİR DAHA DEĞİŞMEZ; APPROVED'a
 * geçişte ({@code #approve}) bu dondurulmuş değerle sayılan miktar karşılaştırılıp jenerik
 * {@code StockMovementService} üzerinden otomatik düzeltme hareketleri işlenir.
 */
@Entity
@Table(name = "stock_countings")
@Getter
@Setter
@NoArgsConstructor
public class StockCounting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "counting_number", nullable = false, length = 50)
    private String countingNumber;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "responsible_name", length = 150)
    private String responsibleName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StockCountingStatus status = StockCountingStatus.DRAFT;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;
}
