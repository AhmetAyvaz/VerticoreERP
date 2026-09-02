package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterRuleVersion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §36/§64/§67. */
public interface EdefterRuleVersionRepository extends JpaRepository<EdefterRuleVersion, Long> {

    List<EdefterRuleVersion> findByRuleCodeAndIsActiveTrue(String ruleCode);
}
