package com.serp.repository;

import com.serp.domain.accounting.NoteRediscountRun;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteRediscountRunRepository extends JpaRepository<NoteRediscountRun, Long> {
    List<NoteRediscountRun> findByCompanyIdOrderByValuationDateDescIdDesc(Long companyId);
}
