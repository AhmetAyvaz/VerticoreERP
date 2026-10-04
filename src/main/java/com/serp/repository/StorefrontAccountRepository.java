package com.serp.repository;

import com.serp.domain.storefront.StorefrontAccount;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** bkz. Faz S / S3a. */
public interface StorefrontAccountRepository extends JpaRepository<StorefrontAccount, Long> {

    @Query("select a from StorefrontAccount a where a.storefrontId = :storefrontId and lower(a.email) = :email and a.status <> 'DELETED'")
    Optional<StorefrontAccount> findLive(@Param("storefrontId") Long storefrontId, @Param("email") String email);

    Optional<StorefrontAccount> findByIdAndCompanyId(Long id, Long companyId);

    List<StorefrontAccount> findByCompanyIdAndStorefrontIdOrderByIdDesc(Long companyId, Long storefrontId);
}
