package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt (madde 87'de kurulan tek-
 * kullanıcılı, id'siz mimariyi genişletir). Artık BAĞIMSIZ, id'li sayım fişleridir - Sayfa 1
 * (`/inventory/counting/list`, sidebar'daki TEK giriş noktası) tüm fişleri listeler; Sayfa 2
 * (`/inventory/counting/scanner/:id`) ve Sayfa 3 (`/inventory/counting/diff-analysis/:id`)
 * sidebar'da YER ALMAZ, yalnızca liste ekranındaki durum-bazlı aksiyon butonlarından açılır
 * (bkz. GÖREV bölüm 1 "SADECE... Sidebar menüsüne eklenecektir").
 *
 * <p>"Eşzamanlı Sayım (Multi-User)" - {@link #warehouseId}/{@link #responsibleName} sayımın
 * KENDİSİNE ait sabit bilgilerdir ("Ana Sorumlu" - sayımı BAŞLATAN kişi); GERÇEK "Katılan
 * Personeller" listesi AYRI bir tablo/alan DEĞİLDİR - {@code stock_counting_items}teki
 * DISTINCT {@code user_id} değerlerinden türetilir (bkz. StockCountingService#participants) -
 * kim okuturasa OTOMATİK katılımcı olur, ayrı bir "davet et" adımı YOK.
 *
 * <p>"Dinamik Stok Görünürlüğü" - {@link #isBlindCounting} true iken Sayfa 2 sistem stoğunu
 * HİÇ göstermez; false iken o depo/ürün için CANLI (henüz dondurulmamış) bakiyeyi referans
 * olarak gösterir (bkz. StockCountingService#buildLineDtos). Sayım modu ne olursa olsun Sayfa
 * 3 (diff-analysis) HER ZAMAN dondurulmuş sistem stoğunu (bkz. {@code stock_counting_snapshots},
 * V52) gösterir - GÖREV'in "Sayım modu ne olursa olsun bu ekranda... karşılaştırılır" kuralı.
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

    @Column(columnDefinition = "TEXT")
    private String description;

    /** bkz. sınıf yorumu "Dinamik Stok Görünürlüğü" - true: Kör Sayım (varsayılan), false:
     * Açık Sayım. Sayım BAŞLADIKTAN SONRA değiştirilemez (bkz. StockCountingService - bu alan
     * yalnızca oluşturma sırasında set edilir). */
    @Column(name = "is_blind_counting", nullable = false)
    private Boolean isBlindCounting = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StockCountingStatus status = StockCountingStatus.SAYIMDA;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;
}
