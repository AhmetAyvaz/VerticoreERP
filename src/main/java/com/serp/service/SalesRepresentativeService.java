package com.serp.service;

import com.serp.domain.sales.EmploymentType;
import com.serp.domain.sales.SalesRepresentative;
import com.serp.repository.SalesRepresentativeRepository;
import com.serp.web.dto.CreateSalesRepresentativeRequest;
import com.serp.web.dto.UpdateSalesRepresentativeRequest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi kartı doğrulama ve kayıt kuralları.
 * {@code Driver}Service deseniyle AYNI (master-data CRUD + soft-delete).
 */
@Service
public class SalesRepresentativeService {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L} .'-]+$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final SalesRepresentativeRepository repository;
    private final DocumentSequenceService documentSequenceService;

    public SalesRepresentativeService(
            SalesRepresentativeRepository repository, DocumentSequenceService documentSequenceService) {
        this.repository = repository;
        this.documentSequenceService = documentSequenceService;
    }

    public List<SalesRepresentative> list(Long companyId) {
        return repository.findByCompanyIdAndIsDeletedFalseOrderByCodeAsc(companyId);
    }

    public List<SalesRepresentative> listActive(Long companyId) {
        return repository.findByCompanyIdAndIsActiveTrueAndIsDeletedFalseOrderByCodeAsc(companyId);
    }

    public SalesRepresentative get(Long companyId, Long id) {
        return repository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plasiyer bulunamadı: " + id));
    }

    @Transactional
    public SalesRepresentative create(Long companyId, Long userId, CreateSalesRepresentativeRequest req) {
        SalesRepresentative r = new SalesRepresentative();
        r.setCompanyId(companyId);
        r.setCreatedBy(userId);
        r.setCreatedAt(LocalDateTime.now());
        r.setUpdatedAt(LocalDateTime.now());

        String code = req.getCode() == null ? "" : req.getCode().trim().toUpperCase();
        if (code.isEmpty()) {
            code = "PLS-" + String.format("%03d", documentSequenceService.next(companyId, "SALES_REP_CODE"));
        }
        if (repository.existsByCompanyIdAndCodeAndIsDeletedFalse(companyId, code)) {
            throw new BusinessRuleViolationException("Bu plasiyer kodu zaten kullanımda: " + code);
        }
        r.setCode(code);
        applyAndValidate(r, req.getFirstName(), req.getLastName(), req.getNationalId(), req.getEmploymentType(),
                req.getPhone(), req.getEmail(), req.getRegion(), req.getCommissionRate(), req.getIsActive());
        return repository.save(r);
    }

    @Transactional
    public SalesRepresentative update(Long companyId, Long id, UpdateSalesRepresentativeRequest req) {
        SalesRepresentative r = get(companyId, id);
        applyAndValidate(r, req.getFirstName(), req.getLastName(), req.getNationalId(), req.getEmploymentType(),
                req.getPhone(), req.getEmail(), req.getRegion(), req.getCommissionRate(), req.getIsActive());
        r.setUpdatedAt(LocalDateTime.now());
        return repository.save(r);
    }

    @Transactional
    public void softDelete(Long companyId, Long id) {
        SalesRepresentative r = get(companyId, id);
        r.setIsDeleted(true);
        r.setIsActive(false);
        r.setUpdatedAt(LocalDateTime.now());
        repository.save(r);
    }

    private void applyAndValidate(
            SalesRepresentative r, String firstName, String lastName, String nationalId, String employmentType,
            String phone, String email, String region, BigDecimal commissionRate, Boolean isActive) {
        String first = firstName == null ? "" : firstName.trim();
        String last = lastName == null ? "" : lastName.trim();
        if (first.isEmpty()) {
            throw new BusinessRuleViolationException("Ad zorunludur");
        }
        if (last.isEmpty()) {
            throw new BusinessRuleViolationException("Soyad zorunludur");
        }
        if (!NAME_PATTERN.matcher(first).matches() || !NAME_PATTERN.matcher(last).matches()) {
            throw new BusinessRuleViolationException("Ad/Soyad yalnızca harf ve boşluk içerebilir");
        }

        String nid = nationalId == null ? null : nationalId.trim();
        if (nid != null && !nid.isEmpty()) {
            if (nid.matches("\\d{11}") && !TcknValidator.isValidMod11(nid)) {
                throw new BusinessRuleViolationException("Geçersiz TC Kimlik No (MOD11 doğrulaması başarısız)");
            }
            if (!nid.matches("\\d{10,11}")) {
                throw new BusinessRuleViolationException("TC No 11, VKN 10 haneli sayısal olmalıdır");
            }
        }

        EmploymentType type;
        try {
            type = EmploymentType.valueOf(employmentType == null ? "INTERNAL" : employmentType.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleViolationException("Geçersiz çalışma statüsü: " + employmentType);
        }

        String mail = email == null ? null : email.trim();
        if (mail != null && !mail.isEmpty() && !EMAIL_PATTERN.matcher(mail).matches()) {
            throw new BusinessRuleViolationException("Geçersiz e-posta adresi");
        }

        BigDecimal rate = commissionRate == null ? BigDecimal.ZERO : commissionRate;
        if (rate.signum() < 0 || rate.compareTo(new BigDecimal("100")) > 0) {
            throw new BusinessRuleViolationException("Prim oranı 0 ile 100 arasında olmalıdır");
        }

        r.setFirstName(first);
        r.setLastName(last);
        r.setNationalId(nid == null || nid.isEmpty() ? null : nid);
        r.setEmploymentType(type);
        r.setPhone(phone == null || phone.trim().isEmpty() ? null : phone.trim());
        r.setEmail(mail == null || mail.isEmpty() ? null : mail);
        r.setRegion(region == null || region.trim().isEmpty() ? null : region.trim());
        r.setCommissionRate(rate);
        r.setIsActive(isActive == null ? Boolean.TRUE : isActive);
    }
}
