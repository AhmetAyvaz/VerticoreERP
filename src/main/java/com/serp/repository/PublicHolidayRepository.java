package com.serp.repository;

import com.serp.domain.hr.PublicHoliday;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PublicHolidayRepository extends JpaRepository<PublicHoliday, Long> {
    List<PublicHoliday> findByCompanyIdAndHolidayDateBetween(Long companyId, LocalDate from, LocalDate to);
}
