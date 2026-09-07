package com.serp.web;

import com.serp.domain.hr.LeaveTypeRule;
import com.serp.domain.parameter.ParameterValue;
import com.serp.domain.parameter.ParameterValueValidator;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.domain.parameter.catalog.ScopeType;
import com.serp.repository.LeaveTypeRuleRepository;
import com.serp.repository.ParameterValueRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-021] / [TC-PUANTAJ-006/007]) - İK kurulum:
 * yıl-bazlı bordro parametre versiyonları + yasal izin türü kuralları CRUD.
 *
 * <p>bkz. test.md FP-01 FAZ 3 - yıl-bazlı bordro parametreleri artık ayrı
 * {@code payroll_parameter_versions} tablosunda değil, birleşik {@code parameter_value}
 * tablosunda COMPANY kapsamlı tarih-dilimleri olarak tutulur. Ekran sözleşmesi ({@code id},
 * {@code paramKey}, {@code validFrom}, {@code paramValue}, {@code note}) korunur.
 */
@RestController
@RequestMapping("/api/hr/setup")
public class HrPayrollSetupController {

    private final ParameterValueRepository parameterValueRepository;
    private final LeaveTypeRuleRepository leaveRuleRepository;

    public HrPayrollSetupController(ParameterValueRepository parameterValueRepository,
            LeaveTypeRuleRepository leaveRuleRepository) {
        this.parameterValueRepository = parameterValueRepository;
        this.leaveRuleRepository = leaveRuleRepository;
    }

    /** Ekran sözleşmesi: eski {@code PayrollParameterVersion} alan adlarıyla birebir. */
    public record PayrollParamDto(Long id, String paramKey, LocalDate validFrom, String paramValue, String note) {
        static PayrollParamDto of(ParameterValue v) {
            return new PayrollParamDto(v.getId(), v.getParamKey(), v.getValidFrom(), v.getParamValue(), v.getNote());
        }
    }

    // ── Yıl-bazlı bordro parametreleri (parameter_value COMPANY dilimleri) ──
    @GetMapping("/payroll-parameters")
    public List<PayrollParamDto> listParams() {
        return parameterValueRepository.findCompanyScopedByPrefix(CurrentUser.get().companyId(), "HR\\_%").stream()
                .map(PayrollParamDto::of)
                .toList();
    }

    @PostMapping("/payroll-parameters")
    @Transactional
    public PayrollParamDto saveParam(@RequestBody PayrollParamDto body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        String key = body.paramKey() == null ? "" : body.paramKey().trim().toUpperCase(java.util.Locale.ROOT);
        if (key.isBlank()) {
            throw new BusinessRuleViolationException("Parametre anahtarı zorunludur");
        }
        if (!key.startsWith("HR_")) {
            throw new BusinessRuleViolationException("Bu ekran yalnızca HR_ önekli bordro parametrelerini yönetir");
        }
        if (body.validFrom() == null) {
            throw new BusinessRuleViolationException("Geçerlilik başlangıcı zorunludur");
        }
        if (body.paramValue() == null || body.paramValue().isBlank()) {
            throw new BusinessRuleViolationException("Parametre değeri zorunludur");
        }
        // Katalog varsa tip/enum/min/max/regex doğrula; yoksa (aile veya listelenmemiş HR key) ham kabul.
        String value = ParameterCatalog.byKey(key)
                .map(def -> ParameterValueValidator.validateAndNormalize(def, body.paramValue().trim()))
                .orElse(body.paramValue().trim());

        ParameterValue target = body.id() != null
                ? parameterValueRepository.findById(body.id())
                        .filter(p -> companyId.equals(p.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Parametre bulunamadı"))
                : parameterValueRepository.findCompanySlice(companyId, key, body.validFrom())
                        .orElseGet(ParameterValue::new);

        boolean isNew = target.getId() == null;
        target.setCompanyId(companyId);
        target.setParamKey(key);
        target.setScopeType(ScopeType.COMPANY);
        target.setScopeId(null);
        target.setValidFrom(body.validFrom());
        target.setParamValue(value);
        target.setNote(body.note());
        if (isNew) {
            target.setCreatedBy(userId);
            target.setCreatedAt(LocalDateTime.now());
        } else {
            target.setUpdatedBy(userId);
            target.setUpdatedAt(LocalDateTime.now());
        }
        return PayrollParamDto.of(parameterValueRepository.saveAndFlush(target));
    }

    @DeleteMapping("/payroll-parameters/{id}")
    @Transactional
    public void deleteParam(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        parameterValueRepository.findById(id)
                .filter(p -> companyId.equals(p.getCompanyId()))
                .filter(p -> p.getScopeType() == ScopeType.COMPANY && p.getParamKey().startsWith("HR_"))
                .ifPresent(parameterValueRepository::delete);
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
