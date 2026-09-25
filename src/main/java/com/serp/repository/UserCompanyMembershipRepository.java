package com.serp.repository;

import com.serp.domain.user.UserCompanyMembership;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserCompanyMembershipRepository extends JpaRepository<UserCompanyMembership, Long> {
    List<UserCompanyMembership> findByUserIdAndIsActiveTrue(Long userId);

    Optional<UserCompanyMembership> findByUserIdAndCompanyId(Long userId, Long companyId);

    List<UserCompanyMembership> findByCompanyId(Long companyId);

    long countByCompanyIdAndIsActiveTrue(Long companyId);
}
