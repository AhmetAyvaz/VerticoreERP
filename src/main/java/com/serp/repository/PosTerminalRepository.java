package com.serp.repository;

import com.serp.domain.pos.PosTerminal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosTerminalRepository extends JpaRepository<PosTerminal, Long> {

    List<PosTerminal> findByCompanyIdAndIsDeletedFalse(Long companyId);

    List<PosTerminal> findByStoreIdAndIsDeletedFalse(Long storeId);
}
