package com.serp.service;

import com.serp.domain.accounting.AccountMappingDimensionType;
import com.serp.domain.accounting.AccountMappingRule;
import com.serp.domain.common.PartyType;
import com.serp.repository.AccountMappingRuleRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.SupplierRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 - {@code com.serp.engine.token.
 * CustomerOverrideAccountTokenStrategy}/{@code SupplierOverrideAccountTokenStrategy}'nin
 * kullandığı gerçek çözümleme mantığı. {@link com.serp.engine.VatRateAccountRouter}'daki
 * "hesapla → hesap planında var mı doğrula → yoksa güvenli varsayılana düş + log.warn" desenini
 * birebir mirror alır - tek fark, KDV oranı yerine (companyId, partyType, partyId) boyutuyla
 * çalışması.
 */
@Service
public class AccountMappingResolverService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AccountMappingResolverService.class);

    private final AccountMappingRuleRepository accountMappingRuleRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;

    public AccountMappingResolverService(
            AccountMappingRuleRepository accountMappingRuleRepository,
            ChartOfAccountRepository chartOfAccountRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository) {
        this.accountMappingRuleRepository = accountMappingRuleRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
    }

    /**
     * @param baseAccountCode olay kuralının literal hesabı (120.01/320.01) - eşleştirme yoksa
     *                        ya da hedef hesap artık geçersizse AYNEN döner (sessiz, log YOK -
     *                        bu, eşleştirme tanımlamamış %99 şirket için varsayılan yoldur).
     */
    public String resolveOverride(Long companyId, PartyType partyType, Long partyId, String baseAccountCode) {
        if (partyId == null) {
            return baseAccountCode;
        }
        String candidate = candidateFor(companyId, partyType, partyId);
        if (candidate == null) {
            return baseAccountCode;
        }
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, candidate).isPresent()) {
            return candidate;
        }
        log.warn("Hesap eşleştirmesi '{}' (companyId={}, partyType={}, partyId={}) hesap planında yok - "
                + "'{}' varsayılan hesabına yönlendirildi. Hesap Eşleştirme Kuralları ekranından "
                + "tanımı düzeltin ya da hesap planına bu kodu ekleyin.",
                candidate, companyId, partyType, partyId, baseAccountCode);
        return baseAccountCode;
    }

    private String candidateFor(Long companyId, PartyType partyType, Long partyId) {
        Optional<AccountMappingRule> direct = accountMappingRuleRepository
                .findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueIdAndIsActiveTrue(
                        companyId, partyType, AccountMappingDimensionType.CARI, partyId);
        if (direct.isPresent()) {
            return direct.get().getTargetAccountCode();
        }
        Long groupId = groupIdOf(companyId, partyType, partyId);
        if (groupId == null) {
            return null;
        }
        return accountMappingRuleRepository
                .findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueIdAndIsActiveTrue(
                        companyId, partyType, AccountMappingDimensionType.CARI_GRUBU, groupId)
                .map(AccountMappingRule::getTargetAccountCode)
                .orElse(null);
    }

    private Long groupIdOf(Long companyId, PartyType partyType, Long partyId) {
        if (partyType == PartyType.CUSTOMER) {
            return customerRepository.findByIdAndCompanyIdAndIsDeletedFalse(partyId, companyId)
                    .map(c -> c.getCustomerGroupId()).orElse(null);
        }
        return supplierRepository.findByIdAndCompanyIdAndIsDeletedFalse(partyId, companyId)
                .map(s -> s.getSupplierGroupId()).orElse(null);
    }
}
