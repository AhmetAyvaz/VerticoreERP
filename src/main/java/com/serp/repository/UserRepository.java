package com.serp.repository;

import com.serp.domain.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    /** bkz. PROGRESS.md madde 69 (Rapor 3 - Kasiyer dropdown/ad çözümlemesi). */
    List<User> findByCompanyId(Long companyId);
}
