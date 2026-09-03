package com.serp.repository;

import com.serp.domain.accounting.NoteRediscountLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteRediscountLineRepository extends JpaRepository<NoteRediscountLine, Long> {
    List<NoteRediscountLine> findByRunId(Long runId);
}
