package com.serp.repository;

import com.serp.domain.inventory.ProductImage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 11 - Ürün çoklu resim. */
public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findByCompanyIdAndProductIdOrderBySortOrderAsc(Long companyId, Long productId);

    Optional<ProductImage> findByIdAndCompanyId(Long id, Long companyId);

    /** bkz. ProductController#list - N+1-önleyici toplu birincil-resim sorgusu (bkz. birincil barkod deseni). */
    List<ProductImage> findByCompanyIdAndIsPrimaryTrue(Long companyId);

    Optional<ProductImage> findFirstByCompanyIdAndProductIdAndIsPrimaryTrue(Long companyId, Long productId);

    long countByCompanyIdAndProductId(Long companyId, Long productId);
}
