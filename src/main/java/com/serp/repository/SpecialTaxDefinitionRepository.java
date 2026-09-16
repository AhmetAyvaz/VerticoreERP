package com.serp.repository;

import com.serp.domain.accounting.SpecialTaxDefinition;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" tanım modülü. */
public interface SpecialTaxDefinitionRepository extends JpaRepository<SpecialTaxDefinition, Long> {

    List<SpecialTaxDefinition> findByCompanyIdOrderByNameAsc(Long companyId);

    List<SpecialTaxDefinition> findByCompanyIdAndIsActiveTrueOrderByNameAsc(Long companyId);

    Optional<SpecialTaxDefinition> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByCompanyIdAndCodeIgnoreCase(Long companyId, String code);

    boolean existsByCompanyIdAndCodeIgnoreCaseAndIdNot(Long companyId, String code, Long id);

    /** bkz. SpecialTaxAccountRouter - kalemin `specialTaxCode`'undan gerçek tanıma (ve varsa
     * kendi `accountCode`'una) gitmek için. */
    Optional<SpecialTaxDefinition> findByCompanyIdAndCodeIgnoreCase(Long companyId, String code);
}
