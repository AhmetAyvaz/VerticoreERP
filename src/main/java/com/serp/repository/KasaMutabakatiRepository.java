package com.serp.repository;

import com.serp.domain.pos.KasaMutabakati;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KasaMutabakatiRepository extends JpaRepository<KasaMutabakati, Long> {

    List<KasaMutabakati> findByCompanyIdAndBusinessDate(Long companyId, LocalDate businessDate);

    Optional<KasaMutabakati> findByPosTerminalIdAndBusinessDate(Long posTerminalId, LocalDate businessDate);
}
