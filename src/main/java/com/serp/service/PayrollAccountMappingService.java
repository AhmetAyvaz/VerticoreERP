package com.serp.service;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollAccountMapping;
import com.serp.domain.hr.PayrollAccountMappingDimensionType;
import com.serp.domain.hr.PayrollAccountRole;
import com.serp.domain.parameter.MasterDataItem;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.MasterDataItemRepository;
import com.serp.repository.PayrollAccountMappingRepository;
import com.serp.web.dto.hr.PayrollAccountMappingDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 238 FAZ 2 - "Personel Hesap Bağlantısı" (İK &gt; Kurulum) CRUD katmanı.
 * Desen {@link AccountMappingRuleService} İLE AYNI (list/create/update/setStatus/delete,
 * {@link BusinessRuleViolationException} doğrulama, fiziksel silme VAR - bir eşleştirmeyi silmek
 * o personeli/departmanı güvenle varsayılan hesaba geri döndürür). Çözümleme (bir bordro
 * satırında hangi hesabın kullanılacağı) burada DEĞİL, {@link PayrollAccountMappingResolverService}/
 * {@link PayrollJournalBuilder}'da yapılır - bu servis yalnızca admin ekranının tanım kayıtlarını
 * yönetir.
 */
@Service
public class PayrollAccountMappingService {

    private final PayrollAccountMappingRepository repository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final EmployeeRepository employeeRepository;
    private final MasterDataItemRepository masterDataItemRepository;

    public PayrollAccountMappingService(
            PayrollAccountMappingRepository repository,
            ChartOfAccountRepository chartOfAccountRepository,
            EmployeeRepository employeeRepository,
            MasterDataItemRepository masterDataItemRepository) {
        this.repository = repository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.employeeRepository = employeeRepository;
        this.masterDataItemRepository = masterDataItemRepository;
    }

    public List<PayrollAccountMappingDto> list(Long companyId) {
        return repository.findByCompanyIdOrderByIdDesc(companyId).stream().map(m -> toDto(companyId, m)).toList();
    }

    @Transactional
    public PayrollAccountMappingDto create(Long companyId, PayrollAccountMappingDto request) {
        PayrollAccountMappingDimensionType dimensionType = requireDimensionType(request);
        Long dimensionValueId = requireDimensionValueId(dimensionType, request);
        String baseCode = requireBaseCode(request);
        String targetAccountCode = requireTargetAccountCode(companyId, request);
        if (repository.existsByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCode(
                companyId, dimensionType, dimensionValueId, baseCode)) {
            throw new BusinessRuleViolationException(
                    "Bu boyut ve rol için zaten bir hesap eşleştirmesi tanımlı (aynı personel/departman + rol ikinci kez eşleştirilemez).");
        }
        PayrollAccountMapping m = new PayrollAccountMapping();
        m.setCompanyId(companyId);
        m.setDimensionType(dimensionType);
        m.setDimensionValueId(dimensionValueId);
        m.setBaseCode(baseCode);
        m.setTargetAccountCode(targetAccountCode);
        m.setIsActive(request.getIsActive() == null || request.getIsActive());
        m.setCreatedAt(LocalDateTime.now());
        m.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(m));
    }

    @Transactional
    public PayrollAccountMappingDto update(Long companyId, Long id, PayrollAccountMappingDto request) {
        PayrollAccountMapping m = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Personel hesap eşleştirmesi bulunamadı: id=" + id));
        String targetAccountCode = requireTargetAccountCode(companyId, request);
        m.setTargetAccountCode(targetAccountCode);
        if (request.getIsActive() != null) {
            m.setIsActive(request.getIsActive());
        }
        m.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(m));
    }

    @Transactional
    public PayrollAccountMappingDto setStatus(Long companyId, Long id, boolean active) {
        PayrollAccountMapping m = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Personel hesap eşleştirmesi bulunamadı: id=" + id));
        m.setIsActive(active);
        m.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(m));
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        PayrollAccountMapping m = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Personel hesap eşleştirmesi bulunamadı: id=" + id));
        // bkz. sınıf yorumu - bir eşleştirmeyi silmek o personeli/departmanı güvenle varsayılan
        // hesaba geri döndürür, "kullanımda" silme engeli GEREKMİYOR (geçmiş fişler zaten
        // journal_entry_lines'a account_code olarak YAZILMIŞ durumda, bu tanımdan BAĞIMSIZ).
        repository.delete(m);
    }

    private PayrollAccountMappingDto toDto(Long companyId, PayrollAccountMapping m) {
        PayrollAccountMappingDto dto = new PayrollAccountMappingDto();
        dto.setId(m.getId());
        dto.setDimensionType(m.getDimensionType());
        dto.setDimensionValueId(m.getDimensionValueId());
        dto.setDimensionValueLabel(dimensionValueLabelOf(companyId, m));
        dto.setBaseCode(m.getBaseCode());
        dto.setBaseCodeLabel(safeRoleLabel(m.getBaseCode()));
        dto.setTargetAccountCode(m.getTargetAccountCode());
        dto.setTargetAccountName(chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, m.getTargetAccountCode())
                .map(ChartOfAccount::getAccountName).orElse(null));
        dto.setIsActive(m.getIsActive());
        return dto;
    }

    private String dimensionValueLabelOf(Long companyId, PayrollAccountMapping m) {
        if (m.getDimensionType() == PayrollAccountMappingDimensionType.PERSONEL) {
            return employeeRepository.findById(m.getDimensionValueId())
                    .filter(e -> companyId.equals(e.getCompanyId()))
                    .map(Employee::getFullName).orElse("#" + m.getDimensionValueId());
        }
        if (m.getDimensionType() == PayrollAccountMappingDimensionType.SIRKET) {
            return "Şirket Geneli";
        }
        return masterDataItemRepository.findByIdAndCompanyId(m.getDimensionValueId(), companyId)
                .map(MasterDataItem::getName).orElse("#" + m.getDimensionValueId());
    }

    private static String safeRoleLabel(String baseCode) {
        try {
            return PayrollAccountRole.byCode(baseCode).label();
        } catch (IllegalArgumentException ex) {
            return baseCode;
        }
    }

    private PayrollAccountMappingDimensionType requireDimensionType(PayrollAccountMappingDto request) {
        if (request.getDimensionType() == null) {
            throw new IllegalArgumentException("Boyut Tipi (Personel/Departman/Şirket Geneli) zorunludur");
        }
        return request.getDimensionType();
    }

    /** bkz. sınıf yorumu - ŞİRKET boyutu için personel/departman seçimi YOKTUR, {@code
     * dimensionValueId} her zaman {@link PayrollAccountMappingResolverService
     * #COMPANY_WIDE_DIMENSION_VALUE_ID} sentinel'ine normalize edilir (frontend'in gönderdiği
     * değerden BAĞIMSIZ - savunmacı). */
    private Long requireDimensionValueId(PayrollAccountMappingDimensionType dimensionType, PayrollAccountMappingDto request) {
        if (dimensionType == PayrollAccountMappingDimensionType.SIRKET) {
            return PayrollAccountMappingResolverService.COMPANY_WIDE_DIMENSION_VALUE_ID;
        }
        if (request.getDimensionValueId() == null) {
            throw new IllegalArgumentException("Personel/Departman seçimi zorunludur");
        }
        return request.getDimensionValueId();
    }

    private String requireBaseCode(PayrollAccountMappingDto request) {
        if (request.getBaseCode() == null || request.getBaseCode().isBlank()) {
            throw new IllegalArgumentException("Hesap Rolü zorunludur");
        }
        // bkz. sınıf yorumu - geçerli bir rol kodu mu diye PayrollAccountRole'e karşı doğrulanır.
        PayrollAccountRole.byCode(request.getBaseCode());
        return request.getBaseCode();
    }

    private String requireTargetAccountCode(Long companyId, PayrollAccountMappingDto request) {
        if (request.getTargetAccountCode() == null || request.getTargetAccountCode().isBlank()) {
            throw new IllegalArgumentException("Hedef Hesap Kodu zorunludur");
        }
        String code = request.getTargetAccountCode().trim();
        chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, code)
                .orElseThrow(() -> new BusinessRuleViolationException("Hedef hesap kodu şirketin hesap planında bulunamadı: " + code));
        return code;
    }
}
