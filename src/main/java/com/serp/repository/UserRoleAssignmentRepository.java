package com.serp.repository;

import com.serp.domain.user.UserRoleAssignment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRoleAssignmentRepository extends JpaRepository<UserRoleAssignment, Long> {
    List<UserRoleAssignment> findByUserId(Long userId);

    List<UserRoleAssignment> findByUserIdIn(List<Long> userIds);

    void deleteByUserId(Long userId);
}
