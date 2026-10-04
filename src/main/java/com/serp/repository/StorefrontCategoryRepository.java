package com.serp.repository;

import com.serp.domain.storefront.StorefrontCategory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. Faz S / S2c. */
public interface StorefrontCategoryRepository extends JpaRepository<StorefrontCategory, Long> {

    List<StorefrontCategory> findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(Long companyId, Long storefrontId);

    Optional<StorefrontCategory> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(Long storefrontId, String slug, Long id);

    boolean existsByParentId(Long parentId);
}
