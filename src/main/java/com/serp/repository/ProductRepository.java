package com.serp.repository;

import com.serp.domain.inventory.Product;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByCompanyIdAndStockCodeAndIsDeletedFalse(Long companyId, String stockCode);

    /** bkz. PROGRESS madde 135 BÖLÜM E ([TC-PERF-006]) - sunucu-taraflı sayfalama + arama. */
    @Query("SELECT p FROM Product p WHERE p.companyId = :companyId AND p.isDeleted = false AND ("
            + ":q = '' OR LOWER(p.productName) LIKE :q OR LOWER(p.stockCode) LIKE :q)")
    org.springframework.data.domain.Page<Product> searchByCompany(
            @Param("companyId") Long companyId, @Param("q") String q, org.springframework.data.domain.Pageable pageable);

    /** bkz. PROGRESS madde 129 BUG-1 - Sipariş kalemlerindeki her ürün için varlık + şirket +
     * mantıksal-silinme doğrulaması. */
    Optional<Product> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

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

    /** bkz. PROGRESS madde 123 bölüm 3 - ProductTypeService silme guard'ı (kullanımdaki tip silinemez). */
    boolean existsByCompanyIdAndProductTypeAndIsDeletedFalse(Long companyId, String productType);

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 2 - UnitService silme guard'ı (Ana Birim/İkincil
     * Birim olarak kullanımdaki birim kodu silinemez). */
    boolean existsByCompanyIdAndUnitIgnoreCaseAndIsDeletedFalse(Long companyId, String unit);

    boolean existsByCompanyIdAndSecondaryUnitIgnoreCaseAndIsDeletedFalse(Long companyId, String secondaryUnit);

    List<Product> findByCompanyIdAndCategoryIdAndIsDeletedFalse(Long companyId, Long categoryId);

    /** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 2 - "Ürün/Malzeme
     * Kategorisi" filtresi için productId->categoryId eşlemesi). */
    List<Product> findByCompanyIdAndIsDeletedFalse(Long companyId);

    /** bkz. ProductController#quickExpense - saf hizmet şirketinde "serbest kalem" - aynı kategori
     * altında aynı isimde stoksuz kalem varsa YENİDEN kullanılır (idempotent, kart çoğalmasını önler). */
    Optional<Product> findByCompanyIdAndCategoryIdAndTrackingTypeAndProductNameIgnoreCaseAndIsDeletedFalse(
            Long companyId, Long categoryId, String trackingType, String productName);

    // ------------------------------------------------------------------
    // bkz. PROGRESS madde 116 bölüm 7/8/16 - stok rezervasyonu ATOMİK güncellemeleri.
    // Tek bir native `UPDATE` (Postgres satır kilidi) - eşzamanlı iki sipariş onayı arasında
    // stok aşımı YAPISAL OLARAK imkânsız (NumeratorRepository.incrementAndGet ile AYNI ilke).
    // ------------------------------------------------------------------

    /** Kullanılabilir stok ({@code current_stock - qty_reserved}) yeterliyse rezervasyonu
     * artırır ve 1 döner; yetersizse HİÇBİR ŞEY yapmaz ve 0 döner (çağıran reddeder). */
    @Modifying
    @Query(value = """
            UPDATE products SET qty_reserved = qty_reserved + :qty
            WHERE id = :id AND (COALESCE(current_stock,0) - qty_reserved) >= :qty
            """, nativeQuery = true)
    int reserveIfAvailable(@Param("id") Long id, @Param("qty") BigDecimal qty);

    /** Kullanılabilir stok kontrolü YAPMADAN rezervasyonu artırır (INV_ALLOW_NEGATIVE_STOCK=true). */
    @Modifying
    @Query(value = "UPDATE products SET qty_reserved = qty_reserved + :qty WHERE id = :id", nativeQuery = true)
    int reserveUnconditional(@Param("id") Long id, @Param("qty") BigDecimal qty);

    /** Rezervasyonu azaltır; negatife düşmez (bkz. §9/§16). */
    @Modifying
    @Query(value = "UPDATE products SET qty_reserved = GREATEST(0, qty_reserved - :qty) WHERE id = :id", nativeQuery = true)
    int releaseReservation(@Param("id") Long id, @Param("qty") BigDecimal qty);

    /** Beklenen tedariki artırır (Satın Alma Siparişi APPROVED). */
    @Modifying
    @Query(value = "UPDATE products SET qty_on_way = qty_on_way + :qty WHERE id = :id", nativeQuery = true)
    int addOnWay(@Param("id") Long id, @Param("qty") BigDecimal qty);

    /** Beklenen tedariki azaltır; negatife düşmez (mal kabul / iptal). */
    @Modifying
    @Query(value = "UPDATE products SET qty_on_way = GREATEST(0, qty_on_way - :qty) WHERE id = :id", nativeQuery = true)
    int releaseOnWay(@Param("id") Long id, @Param("qty") BigDecimal qty);
}
