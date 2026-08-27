package com.serp.repository;

import com.serp.domain.user.Role;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Long> {
    List<Role> findByCompanyIdOrderByNameAsc(Long companyId);

    Optional<Role> findByIdAndCompanyId(Long id, Long companyId);
}
