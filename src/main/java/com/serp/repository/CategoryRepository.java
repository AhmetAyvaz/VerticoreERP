package com.serp.repository;

import com.serp.domain.inventory.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findByCompanyIdAndIsDeletedFalseOrderByPathAsc(Long companyId);

    List<Category> findByCompanyIdAndStatusTrueAndIsDeletedFalseOrderByPathAsc(Long companyId);

    Optional<Category> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    List<Category> findByCompanyIdAndParentIdAndIsDeletedFalse(Long companyId, Long parentId);

    boolean existsByCompanyIdAndParentIdAndIsDeletedFalse(Long companyId, Long parentId);

    boolean existsByCompanyIdAndParentIdIsNullAndNameIgnoreCaseAndIsDeletedFalse(Long companyId, String name);

    boolean existsByCompanyIdAndParentIdAndNameIgnoreCaseAndIsDeletedFalse(Long companyId, Long parentId, String name);

    /**
     * bkz. GÖREV bölüm 3.C.1 (Döngüsel Bağlantı Engeli) ve 3.C.2 (Pasife Alma Silsilesi) -
     * verilen kategorinin KENDİSİ dahil TÜM alt ağacının id'lerini `WITH RECURSIVE` ile döner.
     * Reparent'ta "yeni ebeveyn, taşınan düğümün kendi alt ağacında mı?" kontrolü ve pasife
     * almada "tüm alt kategoriler de pasifleşsin" kaskadı bu tek sorguyla yapılır.
     */
    @Query(
            value =
                    """
                    WITH RECURSIVE subtree AS (
                        SELECT id FROM categories WHERE id = :categoryId AND company_id = :companyId AND is_deleted = false
                        UNION ALL
                        SELECT c.id FROM categories c
                        JOIN subtree s ON c.parent_id = s.id
                        WHERE c.company_id = :companyId AND c.is_deleted = false
                    )
                    SELECT id FROM subtree
                    """,
            nativeQuery = true)
    List<Long> findSubtreeIds(@Param("companyId") Long companyId, @Param("categoryId") Long categoryId);

    /**
     * bkz. GÖREV bölüm 3.C.3 (Miras Alma / Raporlama Performansı) - bir kategori VE bağlı
     * TÜM alt kategorilerdeki ürünlerin güncel stok toplamı/ürün sayısı, indeksli
     * `WITH RECURSIVE` sorgusuyla tek seferde hesaplanır (N+1 yok, uygulama katmanında
     * ağaç gezinmesi yok).
     */
    @Query(
            value =
                    """
                    WITH RECURSIVE subtree AS (
                        SELECT id FROM categories WHERE id = :categoryId AND company_id = :companyId AND is_deleted = false
                        UNION ALL
                        SELECT c.id FROM categories c
                        JOIN subtree s ON c.parent_id = s.id
                        WHERE c.company_id = :companyId AND c.is_deleted = false
                    )
                    SELECT COALESCE(SUM(p.current_stock), 0) AS totalStock, COUNT(p.id) AS productCount
                    FROM products p
                    WHERE p.company_id = :companyId AND p.is_deleted = false AND p.category_id IN (SELECT id FROM subtree)
                    """,
            nativeQuery = true)
    List<Object[]> aggregateStockBySubtree(@Param("companyId") Long companyId, @Param("categoryId") Long categoryId);

    /** bkz. CategoryService.delete - "gecmis stok hareketi bulunan bir kategori silinemez" (yalnizca BU kategori, alt agac degil - silme zaten yaprak/cocuksuz dugumde calisir). */
    @Query(
            value =
                    """
                    SELECT EXISTS (
                        SELECT 1 FROM stock_movements sm
                        JOIN products p ON p.id = sm.product_id
                        WHERE p.category_id = :categoryId AND sm.company_id = :companyId
                    )
                    """,
            nativeQuery = true)
    boolean existsStockMovementForCategory(@Param("companyId") Long companyId, @Param("categoryId") Long categoryId);

    /** bkz. CategoryService.reparent - taşınan alt ağacın TÜM path'lerini tek UPDATE ile yeniden yazar (eski path önekini yeni önekle değiştirir). */
    @Query(
            value =
                    """
                    UPDATE categories
                    SET path = :newPrefix || substring(path from (char_length(:oldPrefix) + 1)), updated_at = now()
                    WHERE company_id = :companyId AND is_deleted = false AND path LIKE :oldPrefix || '%'
                    """,
            nativeQuery = true)
    @Modifying
    int rewritePathPrefix(
            @Param("companyId") Long companyId, @Param("oldPrefix") String oldPrefix, @Param("newPrefix") String newPrefix);
}
