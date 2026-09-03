package com.serp.web;

import com.serp.domain.hr.PayrollAttendance;
import com.serp.security.CurrentUser;
import com.serp.service.PayrollAttendanceService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 132 FAZ A ([TC-PUANTAJ-001]) - aylık puantaj (devam cetveli) girişi. */
@RestController
@RequestMapping("/api/hr/payroll/attendance")
public class PayrollAttendanceController {

    private final PayrollAttendanceService attendanceService;

    public PayrollAttendanceController(PayrollAttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @GetMapping
    public List<PayrollAttendance> list(@RequestParam Long periodId) {
        return attendanceService.list(CurrentUser.get().companyId(), periodId);
    }

    /** Bir çalışanın bir dönemdeki puantajını topluca kaydeder (replace). */
    @PutMapping
    public List<PayrollAttendance> save(@RequestParam Long periodId, @RequestParam Long employeeId,
            @RequestBody List<Map<String, Object>> days) {
        List<PayrollAttendance> entities = days.stream().map(PayrollAttendanceController::fromMap).toList();
        return attendanceService.replaceForEmployee(CurrentUser.get().companyId(), periodId, employeeId, entities);
    }

    private static PayrollAttendance fromMap(Map<String, Object> m) {
        PayrollAttendance a = new PayrollAttendance();
        a.setWorkDay(LocalDate.parse(String.valueOf(m.get("workDay"))));
        a.setStatusCode(m.get("statusCode") == null ? "N" : String.valueOf(m.get("statusCode")));
        a.setSgkAbsenceCode(m.get("sgkAbsenceCode") == null || String.valueOf(m.get("sgkAbsenceCode")).isBlank()
                ? null : String.valueOf(m.get("sgkAbsenceCode")));
        a.setNormalHours(dec(m.get("normalHours")));
        a.setOt50Hours(dec(m.get("ot50Hours")));
        a.setOt100Hours(dec(m.get("ot100Hours")));
        a.setNightHours(dec(m.get("nightHours")));
        a.setNote(m.get("note") == null ? null : String.valueOf(m.get("note")));
        return a;
    }

    private static BigDecimal dec(Object o) {
        return (o == null || String.valueOf(o).isBlank()) ? BigDecimal.ZERO : new BigDecimal(String.valueOf(o));
    }
}
