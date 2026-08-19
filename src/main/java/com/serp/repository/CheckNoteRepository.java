package com.serp.repository;

import com.serp.domain.finance.CheckNote;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckNoteRepository extends JpaRepository<CheckNote, Long> {}
