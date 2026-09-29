package com.serp.repository;

import com.serp.domain.company.Company;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyRepository extends JpaRepository<Company, Long> {

    /** bkz. ISLETME_KURULUM_BULGULARI.md madde 10 - platform-only hesapların (superadmin vb.)
     * bağlı olduğu, gerçek bir işletmeyi temsil etmeyen tek şirket kaydı. */
    java.util.Optional<Company> findByIsPlatformHomeTrue();
}
