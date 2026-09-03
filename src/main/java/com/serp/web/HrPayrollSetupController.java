package com.serp.web;

import com.serp.domain.hr.LeaveTypeRule;
import com.serp.domain.hr.PayrollParameterVersion;
import com.serp.repository.LeaveTypeRuleRepository;
import com.serp.repository.PayrollParameterVersionRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-021] / [TC-PUANTAJ-006/007]) - İK kurulum:
 * yıl-bazlı bordro parametre versiyonları + yasal izin türü kuralları CRUD.
 */
@RestController
@RequestMapping("/api/hr/setup")
public class HrPayrollSetupController {

    private final PayrollParameterVersionRepository paramRepository;
    private final LeaveTypeRuleRepository leaveRuleRepository;

    public HrPayrollSetupController(PayrollParameterVersionRepository paramRepository,
            LeaveTypeRuleRepository leaveRuleRepository) {
        this.paramRepository = paramRepository;
        this.leaveRuleRepository = leaveRuleRepository;
    }

    // ── Yıl-bazlı bordro parametreleri ──
    @GetMapping("/payroll-parameters")
    public List<PayrollParameterVersion> listParams() {
        return paramRepository.findByCompanyIdOrderByParamKeyAscValidFromAsc(CurrentUser.get().companyId());
    }

    @PostMapping("/payroll-parameters")
    @Transactional
    public PayrollParameterVersion saveParam(@RequestBody PayrollParameterVersion body) {
        Long companyId = CurrentUser.get().companyId();
        if (body.getParamKey() == null || body.getParamKey().isBlank()) {
            throw new BusinessRuleViolationException("Parametre anahtarı zorunludur");
        }
        if (body.getValidFrom() == null) {
            throw new BusinessRuleViolationException("Geçerlilik başlangıcı zorunludur");
        }
        if (body.getParamValue() == null || body.getParamValue().isBlank()) {
            throw new BusinessRuleViolationException("Parametre değeri zorunludur");
        }
        PayrollParameterVersion target = body.getId() != null
                ? paramRepository.findById(body.getId())
                        .filter(p -> companyId.equals(p.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Parametre bulunamadı"))
                : new PayrollParameterVersion();
        target.setCompanyId(companyId);
        target.setParamKey(body.getParamKey().trim());
        target.setValidFrom(body.getValidFrom());
        target.setParamValue(body.getParamValue().trim());
        target.setNote(body.getNote());
        return paramRepository.save(target);
    }

    @DeleteMapping("/payroll-parameters/{id}")
    @Transactional
    public void deleteParam(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        paramRepository.findById(id)
                .filter(p -> companyId.equals(p.getCompanyId()))
                .ifPresent(paramRepository::delete);
    }

    // ── Yasal izin türü kuralları ──
    @GetMapping("/leave-type-rules")
    public List<LeaveTypeRule> listLeaveRules() {
        return leaveRuleRepository.findByCompanyIdOrderByLabelAsc(CurrentUser.get().companyId());
    }

    @PostMapping("/leave-type-rules")
    @Transactional
    public LeaveTypeRule saveLeaveRule(@RequestBody LeaveTypeRule body) {
        Long companyId = CurrentUser.get().companyId();
        if (body.getLeaveType() == null || body.getLeaveType().isBlank()) {
            throw new BusinessRuleViolationException("İzin türü kodu zorunludur");
        }
        LeaveTypeRule target = body.getId() != null
                ? leaveRuleRepository.findById(body.getId())
                        .filter(r -> companyId.equals(r.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Kural bulunamadı"))
                : leaveRuleRepository.findByCompanyIdAndLeaveType(companyId, body.getLeaveType().trim())
                        .orElseGet(LeaveTypeRule::new);
        target.setCompanyId(companyId);
        target.setLeaveType(body.getLeaveType().trim());
        target.setLabel(body.getLabel() == null || body.getLabel().isBlank() ? body.getLeaveType().trim() : body.getLabel().trim());
        target.setStatutoryDays(body.getStatutoryDays());
        target.setIsPaid(body.getIsPaid() == null ? Boolean.TRUE : body.getIsPaid());
        target.setAffectsAnnualBalance(body.getAffectsAnnualBalance() != null && body.getAffectsAnnualBalance());
        target.setDeductsSgkDay(body.getDeductsSgkDay() != null && body.getDeductsSgkDay());
        target.setMaxDaysPerYear(body.getMaxDaysPerYear());
        target.setGenderRestriction(body.getGenderRestriction() == null || body.getGenderRestriction().isBlank()
                ? null : body.getGenderRestriction().trim().toUpperCase());
        target.setNote(body.getNote());
        target.setIsActive(body.getIsActive() == null ? Boolean.TRUE : body.getIsActive());
        return leaveRuleRepository.save(target);
    }

    @DeleteMapping("/leave-type-rules/{id}")
    @Transactional
    public void deleteLeaveRule(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        leaveRuleRepository.findById(id)
                .filter(r -> companyId.equals(r.getCompanyId()))
                .ifPresent(leaveRuleRepository::delete);
    }
}
