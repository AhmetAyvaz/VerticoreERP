package com.serp.repository;

import com.serp.domain.inventory.StockCountingItem;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockCountingItemRepository extends JpaRepository<StockCountingItem, Long> {

    /** bkz. StockCountingItem.java sınıf yorumu - ürün başına KONSOLİDE (tüm katılımcıların
     * TOPLAMI) sayılan miktar. */
    @Query("SELECT i.productId, SUM(i.quantity) FROM StockCountingItem i WHERE i.stockCountingId = :stockCountingId GROUP BY i.productId")
    List<Object[]> consolidatedByProduct(@Param("stockCountingId") Long stockCountingId);

    /** bkz. GÖREV bölüm 3 "Personel Detayı" - ürün + kullanıcı kırılımı. */
    @Query("SELECT i.productId, i.userId, SUM(i.quantity) FROM StockCountingItem i WHERE i.stockCountingId = :stockCountingId "
            + "GROUP BY i.productId, i.userId")
    List<Object[]> consolidatedByProductAndUser(@Param("stockCountingId") Long stockCountingId);

    /** bkz. GÖREV bölüm 1 "Katılan Personeller (Badges)" - kim en az bir kez okuttuysa
     * OTOMATİK katılımcıdır (bkz. StockCounting.java sınıf yorumu). */
    @Query("SELECT DISTINCT i.userId FROM StockCountingItem i WHERE i.stockCountingId = :stockCountingId")
    List<Long> distinctUserIds(@Param("stockCountingId") Long stockCountingId);

    /** bkz. GÖREV bölüm 2 "Silme" aksiyonu - bir ürünün o ANA kadarki konsolide toplamını
     * kendi (tek) satırından değil, TÜM geçmiş satırların toplamından hesaplar (bkz.
     * StockCountingService#removeProduct). */
    @Query("SELECT COALESCE(SUM(i.quantity), 0) FROM StockCountingItem i WHERE i.stockCountingId = :stockCountingId AND i.productId = :productId")
    BigDecimal sumForProduct(@Param("stockCountingId") Long stockCountingId, @Param("productId") Long productId);

    List<StockCountingItem> findByStockCountingIdOrderByScannedAtDesc(Long stockCountingId);

    /** bkz. PROGRESS madde 200 (Bug 3) - approve()'un ürün başına EN SON olayı bulması için;
     * {@code id} (auto-increment ekleme sırası) {@code scannedAt}'ten daha güvenilir bir "en
     * son" sıralaması sağlar (aynı milisaniyede iki olay çakışabilir, id asla çakışmaz). */
    List<StockCountingItem> findByStockCountingIdOrderByIdDesc(Long stockCountingId);
}
