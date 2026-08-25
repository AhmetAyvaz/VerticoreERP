package com.serp.repository;

import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByCompanyId(Long companyId);

    List<LeaveRequest> findByEmployeeId(Long employeeId);

    /** bkz. PayrollService "Bordro Etkisi" - bir personelin, bir ay içinde kesişen, ONAYLI
     * UCRETSIZ/HASTALIK_RAPORU izinleri (bkz. GÖREV bölüm 3.B). */
    @Query("SELECT lr FROM LeaveRequest lr WHERE lr.employeeId = :employeeId AND lr.status = :status "
            + "AND lr.startDate <= :periodEnd AND lr.endDate >= :periodStart")
    List<LeaveRequest> findOverlapping(
            @Param("employeeId") Long employeeId,
            @Param("status") LeaveStatus status,
            @Param("periodStart") LocalDate periodStart,
            @Param("periodEnd") LocalDate periodEnd);
}
