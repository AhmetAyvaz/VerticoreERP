package com.serp.repository;

import com.serp.domain.storefront.StorefrontProduct;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. Faz S / S2c. */
public interface StorefrontProductRepository extends JpaRepository<StorefrontProduct, Long> {

    List<StorefrontProduct> findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(Long companyId, Long storefrontId);

    Optional<StorefrontProduct> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByStorefrontIdAndProductId(Long storefrontId, Long productId);

    boolean existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(Long storefrontId, String slug, Long id);

    boolean existsByCategoryId(Long categoryId);
}
