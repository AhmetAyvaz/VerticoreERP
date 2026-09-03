package com.serp.repository;

import com.serp.domain.hr.PayrollLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PayrollLineRepository extends JpaRepository<PayrollLine, Long> {
    List<PayrollLine> findByPayrollPeriodId(Long payrollPeriodId);

    void deleteByPayrollPeriodId(Long payrollPeriodId);

    /** bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-002]) - kümülatif gelir vergisi matrahı için
     * aynı çalışanın aynı yıl içindeki ÖNCEKİ dönem bordro satırları. */
    @Query("SELECT l FROM PayrollLine l, PayrollPeriod p WHERE l.payrollPeriodId = p.id "
            + "AND l.employeeId = :employeeId AND p.periodYear = :year AND p.periodMonth < :month")
    List<PayrollLine> findPriorLinesInYear(
            @Param("employeeId") Long employeeId, @Param("year") int year, @Param("month") int month);
}
