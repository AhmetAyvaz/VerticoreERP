package com.serp.repository;

import com.serp.domain.inventory.Product;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByCompanyIdAndStockCodeAndIsDeletedFalse(Long companyId, String stockCode);

    /** bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ..." master prompt bölüm 2, kural 3
     * (Eşzamanlılık Güvenliği) - stok düşüm/artırım işlemlerinde race condition'ı engellemek
     * için `SELECT ... FOR UPDATE` (Pessimistic Locking). Yalnızca {@link
     * com.serp.service.StockMovementService#adjustProductStock} içindeki oku-değiştir-yaz
     * (read-modify-write) döngüsünde kullanılır - normal salt-okunur/liste sorgularının
     * hiçbiri bu metodu ÇAĞIRMAZ (gereksiz kilitlenmeyi önlemek için). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);

    /** bkz. GÖREV bölüm 3.C.2 (CategoryService silme guard'i - "altinda aktif urun olan kategori silinemez"). */
    boolean existsByCompanyIdAndCategoryIdAndIsDeletedFalse(Long companyId, Long categoryId);

    List<Product> findByCompanyIdAndCategoryIdAndIsDeletedFalse(Long companyId, Long categoryId);

    /** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 2 - "Ürün/Malzeme
     * Kategorisi" filtresi için productId->categoryId eşlemesi). */
    List<Product> findByCompanyIdAndIsDeletedFalse(Long companyId);
}
