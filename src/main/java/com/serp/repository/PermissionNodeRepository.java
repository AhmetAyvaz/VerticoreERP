package com.serp.repository;

import com.serp.domain.user.PermissionNode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionNodeRepository extends JpaRepository<PermissionNode, Long> {
    List<PermissionNode> findAllByOrderBySortOrderAsc();

    Optional<PermissionNode> findByKey(String key);
}
