package com.serp.service;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.domain.hr.LeaveType;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.LeaveRequestRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.B (İzin Talepleri Listesi).
 */
@Service
public class LeaveRequestService {

    private final LeaveRequestRepository leaveRequestRepository;
    private final EmployeeRepository employeeRepository;
    private final LeaveCalendarService leaveCalendarService;
    private final EmployeeService employeeService;

    public LeaveRequestService(
            LeaveRequestRepository leaveRequestRepository,
            EmployeeRepository employeeRepository,
            LeaveCalendarService leaveCalendarService,
            EmployeeService employeeService) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.employeeRepository = employeeRepository;
        this.leaveCalendarService = leaveCalendarService;
        this.employeeService = employeeService;
    }

    public List<LeaveRequest> list(Long companyId) {
        return leaveRequestRepository.findByCompanyId(companyId);
    }

    /** bkz. sınıf yorumu ve GÖREV bölüm 3.B "Hak Ediş ve Bakiye Kontrolü"/"Hafta Sonu / Tatil
     * Düşümü". */
    @Transactional
    public LeaveRequest create(Long companyId, LeaveRequest request) {
        if (request.getEmployeeId() == null) {
            throw new BusinessRuleViolationException("Personel seçilmelidir");
        }
        Employee employee = employeeRepository.findById(request.getEmployeeId())
                .orElseThrow(() -> new IllegalArgumentException("Personel bulunamadi: id=" + request.getEmployeeId()));
        if (request.getLeaveType() == null) {
            throw new BusinessRuleViolationException("İzin Türü seçilmelidir");
        }
        if (request.getStartDate() == null || request.getEndDate() == null || request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessRuleViolationException("Geçerli bir tarih aralığı giriniz");
        }

        BigDecimal totalDays = leaveCalendarService.totalCalendarDays(request.getStartDate(), request.getEndDate());
        BigDecimal netDays = leaveCalendarService.netWorkingDays(companyId, request.getStartDate(), request.getEndDate());

        // bkz. GÖREV bölüm 3.B - yalnızca YILLIK izin talebinde hak ediş bakiyesi kontrol
        // edilir (Mazeret/Rapor/Ücretsiz hak ediş bakiyesinden DÜŞMEZ - farklı bir iş kavramı).
        if (request.getLeaveType() == LeaveType.YILLIK) {
            int entitlement = employeeService.annualLeaveEntitlementDays(employee, request.getStartDate());
            BigDecimal usedThisYear = usedYillikDaysInYear(request.getEmployeeId(), request.getStartDate().getYear());
            BigDecimal remaining = BigDecimal.valueOf(entitlement).subtract(usedThisYear);
            if (netDays.compareTo(remaining) > 0) {
                throw new BusinessRuleViolationException(
                        "Kalan İzin Bakiyesi Yetersiz (Kalan: " + remaining + " gün, Talep Edilen: " + netDays + " gün)");
            }
        }

        LeaveRequest leaveRequest = new LeaveRequest();
        leaveRequest.setCompanyId(companyId);
        leaveRequest.setEmployeeId(request.getEmployeeId());
        leaveRequest.setLeaveType(request.getLeaveType());
        leaveRequest.setStartDate(request.getStartDate());
        leaveRequest.setEndDate(request.getEndDate());
        leaveRequest.setTotalDays(totalDays);
        leaveRequest.setNetDays(netDays);
        leaveRequest.setStatus(LeaveStatus.BEKLIYOR);
        leaveRequest.setReason(request.getReason());
        leaveRequest.setCreatedAt(LocalDateTime.now());
        return leaveRequestRepository.save(leaveRequest);
    }

    @Transactional
    public LeaveRequest approve(Long companyId, Long id) {
        return decide(companyId, id, LeaveStatus.ONAYLANDI);
    }

    @Transactional
    public LeaveRequest reject(Long companyId, Long id) {
        return decide(companyId, id, LeaveStatus.REDDEDILDI);
    }

    private LeaveRequest decide(Long companyId, Long id, LeaveStatus newStatus) {
        LeaveRequest leaveRequest = leaveRequestRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("İzin talebi bulunamadi: id=" + id));
        if (!companyId.equals(leaveRequest.getCompanyId())) {
            throw new IllegalArgumentException("İzin talebi bulunamadi: id=" + id);
        }
        if (leaveRequest.getStatus() != LeaveStatus.BEKLIYOR) {
            throw new BusinessRuleViolationException("Yalnızca Bekliyor durumundaki talepler onaylanabilir/reddedilebilir");
        }
        leaveRequest.setStatus(newStatus);
        leaveRequest.setDecidedAt(LocalDateTime.now());
        return leaveRequestRepository.save(leaveRequest);
    }

    private BigDecimal usedYillikDaysInYear(Long employeeId, int year) {
        return leaveRequestRepository.findByEmployeeId(employeeId).stream()
                .filter(lr -> lr.getLeaveType() == LeaveType.YILLIK)
                .filter(lr -> lr.getStatus() == LeaveStatus.ONAYLANDI || lr.getStatus() == LeaveStatus.BEKLIYOR)
                .filter(lr -> lr.getStartDate().getYear() == year)
                .map(LeaveRequest::getNetDays)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
