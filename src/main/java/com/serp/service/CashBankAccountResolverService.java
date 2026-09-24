package com.serp.service;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.repository.CashBankAccountRepository;
import org.springframework.stereotype.Service;

/**
 * Kasa/banka hesap parametrelerini (bkz. serp-spec.md SS9.3
 * "Cozumlenebilir Token'lar" ve SS1.14/SS6.9) tek yerden cozumler; hem
 * {@code posting_rule_lines} token stratejileri hem de fatura onay
 * servisleri (tahsilat kaydi) tarafindan kullanilir.
 */
@Service
public class CashBankAccountResolverService {

    private final SystemParameterService systemParameterService;
    private final CashBankAccountRepository cashBankAccountRepository;

    public CashBankAccountResolverService(
            SystemParameterService systemParameterService, CashBankAccountRepository cashBankAccountRepository) {
        this.systemParameterService = systemParameterService;
        this.cashBankAccountRepository = cashBankAccountRepository;
    }

    /** source=POS -&gt; POS_DEFAULT_CASH_ACCOUNT_ID, source=VAN_SALES -&gt; SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID, digerleri -&gt; SALES_INV_DEFAULT_CASH_ACCOUNT_ID. */
    public CashBankAccount resolveSalesCashAccount(Long companyId, DocumentSource source) {
        String paramKey = switch (source == null ? DocumentSource.STANDARD : source) {
            case POS -> "POS_DEFAULT_CASH_ACCOUNT_ID";
            case VAN_SALES -> "SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID";
            case STANDARD -> "SALES_INV_DEFAULT_CASH_ACCOUNT_ID";
        };
        return findByParam(companyId, paramKey);
    }

    /** PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID'ye cozumlenir. */
    public CashBankAccount resolvePurchasePaymentAccount(Long companyId) {
        return findByParam(companyId, "PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID");
    }

    private CashBankAccount findByParam(Long companyId, String paramKey) {
        Long accountId = systemParameterService.getLong(companyId, paramKey);
        if (accountId == null) {
            throw new IllegalStateException("'" + paramLabel(paramKey) + "' ayarlanmamış. Sistem > Kontrol "
                    + "Paneli ekranından bu parametreye bir Kasa/Banka kartı seçin.");
        }
        return cashBankAccountRepository
                .findById(accountId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalStateException("'" + paramLabel(paramKey) + "' parametresinde "
                        + "seçili Kasa/Banka kartı artık mevcut değil (silinmiş olabilir). Sistem > Kontrol "
                        + "Paneli ekranından bu parametreyi geçerli bir karta yeniden ayarlayın."));
    }

    /** bkz. `ParameterCatalog` - Kontrol Paneli'nde bu parametrenin gösterildiği başlık; teknik
     * anahtar (ör. {@code SALES_INV_DEFAULT_CASH_ACCOUNT_ID}) yerine kullanıcıya BUNU gösteririz. */
    private static String paramLabel(String paramKey) {
        return ParameterCatalog.byKey(paramKey).map(def -> def.displayTitle()).orElse(paramKey);
    }
}
