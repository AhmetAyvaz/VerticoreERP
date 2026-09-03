package com.serp.repository;

import com.serp.domain.pos.OkcZReport;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OkcZReportRepository extends JpaRepository<OkcZReport, Long> {
    List<OkcZReport> findByCompanyIdOrderByReportDateDescIdDesc(Long companyId);
    List<OkcZReport> findByCompanyIdAndReportDate(Long companyId, LocalDate reportDate);
    boolean existsByCompanyIdAndDeviceSerialAndReportNo(Long companyId, String deviceSerial, Integer reportNo);
}
