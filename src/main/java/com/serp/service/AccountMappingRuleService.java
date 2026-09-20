package com.serp.service;

import com.serp.domain.accounting.AccountMappingDimensionType;
import com.serp.domain.accounting.AccountMappingRule;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.common.PartyGroup;
import com.serp.domain.common.PartyType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.repository.AccountMappingRuleRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.PartyGroupRepository;
import com.serp.repository.SupplierRepository;
import com.serp.web.dto.AccountMappingRuleDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu) - CRUD katmanı. Çözümleme (bir
 * yevmiye kaydı sırasında hangi hesabın kullanılacağı) burada DEĞİL, {@link
 * AccountMappingResolverService}'te yapılır - bu servis yalnızca admin ekranının tanım
 * kayıtlarını yönetir. Desen {@link UnitService} ile AYNI (list/create/update/setStatus/delete,
 * {@code require*} doğrulama yardımcıları, {@link BusinessRuleViolationException}).
 */
@Service
public class AccountMappingRuleService {

    private final AccountMappingRuleRepository repository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final PartyGroupRepository partyGroupRepository;

    public AccountMappingRuleService(
            AccountMappingRuleRepository repository,
            ChartOfAccountRepository chartOfAccountRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            PartyGroupRepository partyGroupRepository) {
        this.repository = repository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.partyGroupRepository = partyGroupRepository;
    }

    public List<AccountMappingRuleDto> list(Long companyId) {
        return repository.findByCompanyIdOrderByIdDesc(companyId).stream()
                .map(r -> toDto(companyId, r)).toList();
    }

    @Transactional
    public AccountMappingRuleDto create(Long companyId, AccountMappingRuleDto request) {
        PartyType partyType = requirePartyType(request);
        AccountMappingDimensionType dimensionType = requireDimensionType(request);
        Long dimensionValueId = requireDimensionValueId(request);
        String targetAccountCode = requireTargetAccountCode(companyId, request);
        if (repository.existsByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
                companyId, partyType, dimensionType, dimensionValueId)) {
            throw new BusinessRuleViolationException(
                    "Bu boyut için zaten bir hesap eşleştirmesi tanımlı (aynı cari/cari grubu iki kez eşleştirilemez).");
        }
        AccountMappingRule r = new AccountMappingRule();
        r.setCompanyId(companyId);
        r.setPartyType(partyType);
        r.setDimensionType(dimensionType);
        r.setDimensionValueId(dimensionValueId);
        r.setTargetAccountCode(targetAccountCode);
        r.setIsActive(request.getIsActive() == null || request.getIsActive());
        r.setCreatedAt(LocalDateTime.now());
        r.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(r));
    }

    @Transactional
    public AccountMappingRuleDto update(Long companyId, Long id, AccountMappingRuleDto request) {
        AccountMappingRule r = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Hesap eşleştirmesi bulunamadı: id=" + id));
        String targetAccountCode = requireTargetAccountCode(companyId, request);
        r.setTargetAccountCode(targetAccountCode);
        if (request.getIsActive() != null) {
            r.setIsActive(request.getIsActive());
        }
        r.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(r));
    }

    @Transactional
    public AccountMappingRuleDto setStatus(Long companyId, Long id, boolean active) {
        AccountMappingRule r = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Hesap eşleştirmesi bulunamadı: id=" + id));
        r.setIsActive(active);
        r.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(r));
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        AccountMappingRule r = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Hesap eşleştirmesi bulunamadı: id=" + id));
        // bkz. sınıf yorumu - bir eşleştirmeyi silmek o cariyi/grubu güvenle varsayılan (120.01/
        // 320.01) hesaba geri döndürür, "kullanımda" silme engeli GEREKMİYOR.
        repository.delete(r);
    }

    /** bkz. "Hesap Eşleştirme Kuralları" Faz 2 - Müşteri/Tedarikçi formundaki ZORUNLU "Muhasebe
     * Hesap Kodu" alanının sahnenin arkasında yazdığı yer. CARI boyutunda var olan bir satırı
     * (daha önce silinmiş/pasifleştirilmiş olsa bile) bulup GÜNCELLER ve isActive=true yapar
     * (reaktivasyon) - yoksa yeni bir CARI satırı açar. Unique index (company_id, party_type,
     * dimension_type, dimension_value_id) üzerinde bu yüzden asla ikinci bir satır açılmaz. */
    @Transactional
    public void upsertCariMapping(Long companyId, PartyType partyType, Long partyId, String targetAccountCode) {
        if (targetAccountCode == null || targetAccountCode.isBlank()) {
            throw new BusinessRuleViolationException("Muhasebe Hesap Kodu zorunludur");
        }
        String code = requireValidAccountCode(companyId, targetAccountCode.trim());
        AccountMappingRule r = repository
                .findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
                        companyId, partyType, AccountMappingDimensionType.CARI, partyId)
                .orElseGet(AccountMappingRule::new);
        boolean isNew = r.getId() == null;
        LocalDateTime now = LocalDateTime.now();
        r.setCompanyId(companyId);
        r.setPartyType(partyType);
        r.setDimensionType(AccountMappingDimensionType.CARI);
        r.setDimensionValueId(partyId);
        r.setTargetAccountCode(code);
        r.setIsActive(true);
        if (isNew) {
            r.setCreatedAt(now);
        }
        r.setUpdatedAt(now);
        repository.save(r);
    }

    /** bkz. test.md MUH-05 - bir cari (Müşteri/Tedarikçi) silindiğinde (soft-delete) o cariye
     * özel hesap eşleştirmesi artık anlamsız/yetim kalır - {@code dimension_value_id} bilinçli
     * olarak FK olmadığından (bkz. sınıf yorumu) veritabanı bunu kendiliğinden temizlemez.
     * CustomerController/SupplierController#softDelete tarafından çağrılır. */
    @Transactional
    public void deleteForParty(Long companyId, PartyType partyType, Long partyId) {
        repository.deleteByCompanyIdAndPartyTypeAndDimensionValueId(companyId, partyType, partyId);
    }

    /** bkz. CustomerController/SupplierController.groupNameMap ile AYNI desen - toplu map, N+1
     * önler (liste/arama/get/create/update'teki her toDto çağrısında kullanılır). */
    public Map<Long, String> cariAccountCodesByPartyId(Long companyId, PartyType partyType) {
        return repository
                .findByCompanyIdAndPartyTypeAndDimensionType(companyId, partyType, AccountMappingDimensionType.CARI)
                .stream()
                .filter(AccountMappingRule::getIsActive)
                .collect(Collectors.toMap(
                        AccountMappingRule::getDimensionValueId, AccountMappingRule::getTargetAccountCode, (a, b) -> b));
    }

    private AccountMappingRuleDto toDto(Long companyId, AccountMappingRule r) {
        AccountMappingRuleDto dto = new AccountMappingRuleDto();
        dto.setId(r.getId());
        dto.setPartyType(r.getPartyType());
        dto.setDimensionType(r.getDimensionType());
        dto.setDimensionValueId(r.getDimensionValueId());
        dto.setDimensionValueLabel(dimensionValueLabelOf(companyId, r));
        dto.setTargetAccountCode(r.getTargetAccountCode());
        dto.setTargetAccountName(chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, r.getTargetAccountCode())
                .map(ChartOfAccount::getAccountName).orElse(null));
        dto.setIsActive(r.getIsActive());
        return dto;
    }

    private String dimensionValueLabelOf(Long companyId, AccountMappingRule r) {
        if (r.getDimensionType() == AccountMappingDimensionType.CARI) {
            if (r.getPartyType() == PartyType.CUSTOMER) {
                return customerRepository.findByIdAndCompanyIdAndIsDeletedFalse(r.getDimensionValueId(), companyId)
                        .map(Customer::getCompanyName).orElse("#" + r.getDimensionValueId());
            }
            return supplierRepository.findByIdAndCompanyIdAndIsDeletedFalse(r.getDimensionValueId(), companyId)
                    .map(Supplier::getCompanyName).orElse("#" + r.getDimensionValueId());
        }
        return partyGroupRepository.findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(
                        r.getDimensionValueId(), companyId, r.getPartyType())
                .map(PartyGroup::getName).orElse("#" + r.getDimensionValueId());
    }

    private PartyType requirePartyType(AccountMappingRuleDto request) {
        if (request.getPartyType() == null) {
            throw new IllegalArgumentException("Cari Tipi (Müşteri/Tedarikçi) zorunludur");
        }
        return request.getPartyType();
    }

    private AccountMappingDimensionType requireDimensionType(AccountMappingRuleDto request) {
        if (request.getDimensionType() == null) {
            throw new IllegalArgumentException("Boyut Tipi (Cari/Cari Grubu) zorunludur");
        }
        return request.getDimensionType();
    }

    private Long requireDimensionValueId(AccountMappingRuleDto request) {
        if (request.getDimensionValueId() == null) {
            throw new IllegalArgumentException("Cari/Cari Grubu seçimi zorunludur");
        }
        return request.getDimensionValueId();
    }

    /** bkz. sınıf yorumu - hedef hesap kodu KAYIT ANINDA hesap planına karşı doğrulanır (admin'e
     * anında hata, resolver'daki sessiz fallback'e güvenilmez). */
    private String requireTargetAccountCode(Long companyId, AccountMappingRuleDto request) {
        if (request.getTargetAccountCode() == null || request.getTargetAccountCode().isBlank()) {
            throw new IllegalArgumentException("Hedef Hesap Kodu zorunludur");
        }
        return requireValidAccountCode(companyId, request.getTargetAccountCode().trim());
    }

    private String requireValidAccountCode(Long companyId, String code) {
        chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, code)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Hedef hesap kodu şirketin hesap planında bulunamadı: " + code));
        return code;
    }
}
