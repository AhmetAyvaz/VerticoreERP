package com.serp.service;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.VatRateAccountMapping;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.VatRateAccountMappingRepository;
import com.serp.web.dto.VatRateAccountMappingDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban Bazlı Hesap Yönlendirmesi CRUD katmanı.
 * Çözümleme (bir yevmiye kaydı sırasında hangi hesabın kullanılacağı) burada DEĞİL, {@link
 * com.serp.engine.VatRateAccountRouter}'da yapılır - bu servis yalnızca admin ekranının tanım
 * kayıtlarını yönetir. Desen {@link AccountMappingRuleService} ile AYNI.
 */
@Service
public class VatRateAccountMappingService {

    private final VatRateAccountMappingRepository repository;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public VatRateAccountMappingService(
            VatRateAccountMappingRepository repository, ChartOfAccountRepository chartOfAccountRepository) {
        this.repository = repository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    public List<VatRateAccountMappingDto> list(Long companyId) {
        return repository.findByCompanyIdOrderByBaseCodeAscRatePercentAsc(companyId).stream()
                .map(r -> toDto(companyId, r)).toList();
    }

    @Transactional
    public VatRateAccountMappingDto create(Long companyId, VatRateAccountMappingDto request) {
        String baseCode = requireBaseCode(request);
        Integer rate = requireRatePercent(request);
        String targetAccountCode = requireValidAccountCode(companyId, request);
        if (repository.existsByCompanyIdAndBaseCodeAndRatePercent(companyId, baseCode, rate)) {
            throw new BusinessRuleViolationException(
                    "Bu taban/oran için zaten bir hesap eşleştirmesi tanımlı (aynı taban+oran iki kez eşleştirilemez).");
        }
        VatRateAccountMapping m = new VatRateAccountMapping();
        m.setCompanyId(companyId);
        m.setBaseCode(baseCode);
        m.setRatePercent(rate);
        m.setTargetAccountCode(targetAccountCode);
        m.setIsActive(request.getIsActive() == null || request.getIsActive());
        m.setCreatedAt(LocalDateTime.now());
        m.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(m));
    }

    @Transactional
    public VatRateAccountMappingDto update(Long companyId, Long id, VatRateAccountMappingDto request) {
        VatRateAccountMapping m = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("KDV hesap eşleştirmesi bulunamadı: id=" + id));
        String targetAccountCode = requireValidAccountCode(companyId, request);
        m.setTargetAccountCode(targetAccountCode);
        if (request.getIsActive() != null) {
            m.setIsActive(request.getIsActive());
        }
        m.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(m));
    }

    @Transactional
    public VatRateAccountMappingDto setStatus(Long companyId, Long id, boolean active) {
        VatRateAccountMapping m = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("KDV hesap eşleştirmesi bulunamadı: id=" + id));
        m.setIsActive(active);
        m.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(m));
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        VatRateAccountMapping m = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("KDV hesap eşleştirmesi bulunamadı: id=" + id));
        // bir eşleştirmeyi silmek o taban/oranı güvenle formüle (varsayılan) geri döndürür.
        repository.delete(m);
    }

    private VatRateAccountMappingDto toDto(Long companyId, VatRateAccountMapping m) {
        VatRateAccountMappingDto dto = new VatRateAccountMappingDto();
        dto.setId(m.getId());
        dto.setBaseCode(m.getBaseCode());
        dto.setRatePercent(m.getRatePercent());
        dto.setTargetAccountCode(m.getTargetAccountCode());
        dto.setTargetAccountName(chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, m.getTargetAccountCode())
                .map(ChartOfAccount::getAccountName).orElse(null));
        dto.setIsActive(m.getIsActive());
        return dto;
    }

    private String requireBaseCode(VatRateAccountMappingDto request) {
        if (request.getBaseCode() == null || request.getBaseCode().isBlank()) {
            throw new IllegalArgumentException("Taban zorunludur");
        }
        return request.getBaseCode().trim();
    }

    private Integer requireRatePercent(VatRateAccountMappingDto request) {
        if (request.getRatePercent() == null) {
            throw new IllegalArgumentException("Oran zorunludur");
        }
        return request.getRatePercent();
    }

    /** bkz. sınıf yorumu - hedef hesap kodu KAYIT ANINDA hesap planına karşı doğrulanır (admin'e
     * anında hata, resolver'daki sessiz fallback'e güvenilmez - Cari/ÖTV ile AYNI desen). */
    private String requireValidAccountCode(Long companyId, VatRateAccountMappingDto request) {
        if (request.getTargetAccountCode() == null || request.getTargetAccountCode().isBlank()) {
            throw new IllegalArgumentException("Hedef Hesap Kodu zorunludur");
        }
        String code = request.getTargetAccountCode().trim();
        chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, code)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Hedef hesap kodu şirketin hesap planında bulunamadı: " + code));
        return code;
    }
}
