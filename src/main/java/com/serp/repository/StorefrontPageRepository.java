package com.serp.repository;

import com.serp.domain.storefront.StorefrontPage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. Faz S / S2c. */
public interface StorefrontPageRepository extends JpaRepository<StorefrontPage, Long> {

    List<StorefrontPage> findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(Long companyId, Long storefrontId);

    Optional<StorefrontPage> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(Long storefrontId, String slug, Long id);
}
