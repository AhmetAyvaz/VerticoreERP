package com.serp.repository;

import com.serp.domain.user.UserPermissionOverride;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserPermissionOverrideRepository extends JpaRepository<UserPermissionOverride, Long> {
    List<UserPermissionOverride> findByUserId(Long userId);

    void deleteByUserId(Long userId);
}
