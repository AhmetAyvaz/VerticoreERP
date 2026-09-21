package com.serp.repository;

import com.serp.domain.inventory.Unit;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" tanım modülü. */
public interface UnitRepository extends JpaRepository<Unit, Long> {

    List<Unit> findByCompanyIdOrderBySortOrderAscNameAsc(Long companyId);

    List<Unit> findByCompanyIdAndIsActiveTrueOrderBySortOrderAscNameAsc(Long companyId);

    Optional<Unit> findByIdAndCompanyId(Long id, Long companyId);

    Optional<Unit> findByCompanyIdAndCodeIgnoreCase(Long companyId, String code);

    boolean existsByCompanyIdAndGibCode(Long companyId, String gibCode);

    boolean existsByCompanyIdAndGibCodeAndIdNot(Long companyId, String gibCode, Long id);

    boolean existsByCompanyIdAndCodeIgnoreCase(Long companyId, String code);

    boolean existsByCompanyIdAndCodeIgnoreCaseAndIdNot(Long companyId, String code, Long id);
}
