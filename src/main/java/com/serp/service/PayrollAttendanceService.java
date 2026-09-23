package com.serp.service;

import com.serp.domain.hr.PayrollAttendance;
import com.serp.repository.PayrollAttendanceRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 132 FAZ A ([TC-PUANTAJ-001]) - aylık puantaj kaydı; bordroya eksik gün /
 * fazla mesai girdisi sağlar. */
@Service
public class PayrollAttendanceService {

    private final PayrollAttendanceRepository repository;

    public PayrollAttendanceService(PayrollAttendanceRepository repository) {
        this.repository = repository;
    }

    public List<PayrollAttendance> list(Long companyId, Long periodId) {
        return repository.findByCompanyIdAndPayrollPeriodId(companyId, periodId);
    }

    /** Bir çalışanın bir dönemdeki tüm puantaj günlerini değiştirir (replace). */
    @Transactional
    public List<PayrollAttendance> replaceForEmployee(Long companyId, Long periodId, Long employeeId, List<PayrollAttendance> days) {
        repository.deleteByCompanyIdAndPayrollPeriodIdAndEmployeeId(companyId, periodId, employeeId);
        // Silmeler yeniden eklemeden önce yazılmalı - IDENTITY kimlikte INSERT hemen çalışır, türetilmiş silme ise flush'a
        // kadar bekler; aynı anahtar yeniden kaydedilince tekil kısıt çakışıyordu (madde 242 kapanış planı adım 11).
        repository.flush();
        for (PayrollAttendance d : days) {
            d.setId(null);
            d.setCompanyId(companyId);
            d.setPayrollPeriodId(periodId);
            d.setEmployeeId(employeeId);
        }
        return repository.saveAll(days);
    }

    /** Puantajdan türetilen bordro girdileri: eksik gün, eksik gün nedeni, %50 / %100 mesai saati. */
    public record Derived(BigDecimal missingDays, String missingReasonCode, BigDecimal ot50Hours, BigDecimal ot100Hours) {}

    public Derived derive(Long companyId, Long periodId, Long employeeId) {
        List<PayrollAttendance> days = repository.findByCompanyIdAndPayrollPeriodIdAndEmployeeId(companyId, periodId, employeeId);
        if (days.isEmpty()) {
            return null;
        }
        BigDecimal missing = BigDecimal.ZERO;
        BigDecimal ot50 = BigDecimal.ZERO;
        BigDecimal ot100 = BigDecimal.ZERO;
        String reason = null;
        for (PayrollAttendance d : days) {
            String st = d.getStatusCode() == null ? "N" : d.getStatusCode();
            if (st.equals("U") || st.equals("R") || st.equals("X")) {
                missing = missing.add(BigDecimal.ONE);
                if (d.getSgkAbsenceCode() != null && !d.getSgkAbsenceCode().isBlank()) {
                    reason = reason == null ? d.getSgkAbsenceCode()
                            : (reason.equals(d.getSgkAbsenceCode()) ? reason : "12"); // birden fazla neden
                }
            }
            ot50 = ot50.add(nz(d.getOt50Hours()));
            ot100 = ot100.add(nz(d.getOt100Hours()));
        }
        return new Derived(missing, reason, ot50, ot100);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
