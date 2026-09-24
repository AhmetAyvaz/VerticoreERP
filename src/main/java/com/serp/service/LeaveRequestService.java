package com.serp.service;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.domain.hr.LeaveTypeRule;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.LeaveRequestRepository;
import com.serp.repository.LeaveTypeRuleRepository;
import java.math.BigDecimal;
import java.util.Optional;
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
    private final LeaveTypeRuleRepository leaveTypeRuleRepository;

    public LeaveRequestService(
            LeaveRequestRepository leaveRequestRepository,
            EmployeeRepository employeeRepository,
            LeaveCalendarService leaveCalendarService,
            EmployeeService employeeService,
            LeaveTypeRuleRepository leaveTypeRuleRepository) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.employeeRepository = employeeRepository;
        this.leaveCalendarService = leaveCalendarService;
        this.employeeService = employeeService;
        this.leaveTypeRuleRepository = leaveTypeRuleRepository;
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
                .orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + request.getEmployeeId()));
        if (request.getLeaveType() == null) {
            throw new BusinessRuleViolationException("İzin Türü seçilmelidir");
        }
        if (request.getStartDate() == null || request.getEndDate() == null || request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessRuleViolationException("Geçerli bir tarih aralığı giriniz");
        }

        BigDecimal totalDays = leaveCalendarService.totalCalendarDays(request.getStartDate(), request.getEndDate());
        BigDecimal netDays = leaveCalendarService.netWorkingDays(companyId, request.getStartDate(), request.getEndDate());

        // bkz. PROGRESS madde 135 BÖLÜM D ([TC-PUANTAJ-006/007]) - yasal izin türü kuralları:
        // cinsiyet kısıtı, yasal gün üst sınırı, yıllık kullanım tavanı.
        Optional<LeaveTypeRule> ruleOpt = leaveTypeRuleRepository
                .findByCompanyIdAndLeaveType(companyId, request.getLeaveType());
        if (ruleOpt.isPresent()) {
            LeaveTypeRule rule = ruleOpt.get();
            if (Boolean.FALSE.equals(rule.getIsActive())) {
                throw new BusinessRuleViolationException("Bu izin türü pasif: " + rule.getLabel());
            }
            if (rule.getGenderRestriction() != null && employee.getGender() != null
                    && !rule.getGenderRestriction().equalsIgnoreCase(employee.getGender())) {
                throw new BusinessRuleViolationException(
                        rule.getLabel() + " yalnızca " + ("E".equals(rule.getGenderRestriction()) ? "erkek" : "kadın")
                                + " personel için tanımlıdır");
            }
            if (rule.getStatutoryDays() != null && totalDays.compareTo(rule.getStatutoryDays()) > 0) {
                throw new BusinessRuleViolationException(
                        rule.getLabel() + " için yasal üst sınır " + rule.getStatutoryDays().stripTrailingZeros().toPlainString()
                                + " gündür (talep: " + totalDays.stripTrailingZeros().toPlainString() + ")");
            }
            if (rule.getMaxDaysPerYear() != null) {
                BigDecimal usedSameType = leaveRequestRepository.findByEmployeeId(request.getEmployeeId()).stream()
                        .filter(lr -> request.getLeaveType().equals(lr.getLeaveType()))
                        .filter(lr -> lr.getStatus() == LeaveStatus.ONAYLANDI || lr.getStatus() == LeaveStatus.BEKLIYOR)
                        .filter(lr -> lr.getStartDate().getYear() == request.getStartDate().getYear())
                        .map(LeaveRequest::getTotalDays)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                if (usedSameType.add(totalDays).compareTo(rule.getMaxDaysPerYear()) > 0) {
                    throw new BusinessRuleViolationException(
                            rule.getLabel() + " için yıllık kullanım tavanı aşılıyor (tavan: "
                                    + rule.getMaxDaysPerYear().stripTrailingZeros().toPlainString()
                                    + ", bu yıl kullanılan: " + usedSameType.stripTrailingZeros().toPlainString() + ")");
                }
            }
        }

        // bkz. GÖREV bölüm 3.B - YILLIK izinde (ya da bakiyeden düşen türlerde) hak ediş
        // bakiyesi kontrol edilir.
        boolean affectsAnnual = "YILLIK".equals(request.getLeaveType())
                || ruleOpt.map(r -> Boolean.TRUE.equals(r.getAffectsAnnualBalance())).orElse(false);
        if (affectsAnnual) {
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
        LeaveRequest leaveRequest = leaveRequestRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("İzin talebi bulunamadı: id=" + id));
        if (!companyId.equals(leaveRequest.getCompanyId())) {
            throw new IllegalArgumentException("İzin talebi bulunamadı: id=" + id);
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
                .filter(lr -> "YILLIK".equals(lr.getLeaveType()))
                .filter(lr -> lr.getStatus() == LeaveStatus.ONAYLANDI || lr.getStatus() == LeaveStatus.BEKLIYOR)
                .filter(lr -> lr.getStartDate().getYear() == year)
                .map(LeaveRequest::getNetDays)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
