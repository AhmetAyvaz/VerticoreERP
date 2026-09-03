package com.serp.repository;

import com.serp.domain.common.IdempotencyKey;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {
    Optional<IdempotencyKey> findByCompanyIdAndScopeAndIdemKey(Long companyId, String scope, String idemKey);
}
