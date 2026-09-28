package com.serp.support;

import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.repository.CashBankAccountRepository;

/** Testler için: kasa/banka kartında "varsayılan kullanım" işaretli bir kasa oluşturur (seed kartlar temizlendi; test transaction'ıyla geri alınır). */
public final class CashDefaults {
    private CashDefaults() {}

    public static CashBankAccount mark(CashBankAccountRepository repo, Long companyId, String... usages) {
        CashBankAccount a = new CashBankAccount();
        a.setCompanyId(companyId);
        a.setAccountName("Test Varsayılan Kasa " + System.nanoTime());
        a.setAccountType(AccountType.KASA);
        a.setCurrency("TRY");
        a.setAccountCode("100.01");
        a.setDefaultUsages(String.join(",", usages));
        return repo.saveAndFlush(a);
    }
}
