package com.serp.repository;

import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckNoteRepository extends JpaRepository<CheckNote, Long> {

    List<CheckNote> findByCompanyIdAndStatusAndDueDateBetween(
            Long companyId, CheckStatus status, LocalDate fromInclusive, LocalDate toInclusive);
}
