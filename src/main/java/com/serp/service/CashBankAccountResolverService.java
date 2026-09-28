package com.serp.service;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.finance.CashBankAccount;
import com.serp.repository.CashBankAccountRepository;
import org.springframework.stereotype.Service;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Kasa/banka "varsayılan kullanım" çözümleyici: hangi kartın peşin satış / POS / sıcak satış tahsilatında ve peşin alış
 * ödemesinde kullanılacağı kartın kendisinde işaretlenir (bkz. {@code cash_bank_accounts.default_usages}); hem
 * {@code posting_rule_lines} token stratejileri hem de fatura onay servisleri tarafından kullanılır.
 */
@Service
public class CashBankAccountResolverService {

    /** Kartta işaretlenebilen varsayılan kullanımlar. */
    public enum Usage {
        SALES_STANDARD("Standart Peşin Satış"), POS("POS"), VAN_SALES("Sıcak Satış"), PURCHASE_PAYMENT("Peşin Alış Ödemesi");

        public final String label;

        Usage(String label) {
            this.label = label;
        }
    }

    private final CashBankAccountRepository cashBankAccountRepository;

    public CashBankAccountResolverService(CashBankAccountRepository cashBankAccountRepository) {
        this.cashBankAccountRepository = cashBankAccountRepository;
    }

    /** source=POS -&gt; POS, source=VAN_SALES -&gt; VAN_SALES, diğerleri -&gt; SALES_STANDARD. */
    public CashBankAccount resolveSalesCashAccount(Long companyId, DocumentSource source) {
        return find(companyId, switch (source == null ? DocumentSource.STANDARD : source) {
            case POS -> Usage.POS;
            case VAN_SALES -> Usage.VAN_SALES;
            case STANDARD -> Usage.SALES_STANDARD;
        });
    }

    public CashBankAccount resolvePurchasePaymentAccount(Long companyId) {
        return find(companyId, Usage.PURCHASE_PAYMENT);
    }

    /** Kartın varsayılan olduğu kullanım belirteçleri. */
    public static Set<String> usagesOf(CashBankAccount account) {
        String raw = account.getDefaultUsages();
        return raw == null || raw.isBlank() ? Set.of()
                : Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
    }

    private CashBankAccount find(Long companyId, Usage usage) {
        List<CashBankAccount> accounts = cashBankAccountRepository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId);
        return accounts.stream().filter(a -> usagesOf(a).contains(usage.name())).findFirst()
                .orElseThrow(() -> new IllegalStateException("'" + usage.label + "' için varsayılan Kasa/Banka kartı işaretlenmemiş. "
                        + "Finans > Kasa/Banka Tanımları'nda ilgili kartı düzenleyip 'Varsayılan kullanım' alanından seçin."));
    }
}
