package com.serp.repository;

import com.serp.domain.storefront.DealerApplication;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** bkz. Faz S / S3b. */
public interface DealerApplicationRepository extends JpaRepository<DealerApplication, Long> {

    Optional<DealerApplication> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByStorefrontIdAndTaxNumberAndStatus(Long storefrontId, String taxNumber, String status);

    @Query("select a from DealerApplication a where a.companyId = :companyId and (:status is null or a.status = :status) "
            + "and (:storefrontId is null or a.storefrontId = :storefrontId) order by a.id desc")
    List<DealerApplication> search(@Param("companyId") Long companyId, @Param("status") String status, @Param("storefrontId") Long storefrontId);
}
