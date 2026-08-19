package com.serp.repository;

import com.serp.domain.accounting.JournalEntry;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    long countByCompanyId(Long companyId);
}
