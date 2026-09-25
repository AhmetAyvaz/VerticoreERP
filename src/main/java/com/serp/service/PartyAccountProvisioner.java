package com.serp.service;

import com.serp.domain.accounting.AccountClassifier;
import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.repository.ChartOfAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cari (120/320) kartı hesap kodu verilmeden açılırsa hesap planında sıradaki alt hesabı (120.NN) otomatik açar. */
@Service
public class PartyAccountProvisioner {

    private final ChartOfAccountRepository chartOfAccountRepository;

    public PartyAccountProvisioner(ChartOfAccountRepository chartOfAccountRepository) {
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    /** @return açılan alt hesap kodu; ana hesap (parentCode) hesap planında yoksa null (çağıran zorunlu-alan hatasını verir). */
    @Transactional
    public String createSubAccount(Long companyId, String parentCode, String name) {
        ChartOfAccount parent = chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, parentCode).orElse(null);
        if (parent == null || parent.getAccountLevel() != AccountLevel.ANA_HESAP) {
            return null;
        }
        int max = 0;
        for (ChartOfAccount a : chartOfAccountRepository.findByCompanyId(companyId)) {
            String code = a.getAccountCode();
            if (code != null && code.startsWith(parentCode + ".")) {
                try {
                    max = Math.max(max, Integer.parseInt(code.substring(parentCode.length() + 1)));
                } catch (NumberFormatException ignored) {
                    // 120.SIRKET gibi sayısal olmayan kodlar sıralamayı etkilemez
                }
            }
        }
        String code = String.format("%s.%02d", parentCode, max + 1);
        ChartOfAccount account = new ChartOfAccount();
        account.setCompanyId(companyId);
        account.setAccountCode(code);
        account.setAccountName(name.length() > 120 ? name.substring(0, 120) : name);
        account.setParentCode(parentCode);
        account.setAccountType(parent.getAccountType());
        account.setAccountLevel(AccountLevel.ALT_HESAP);
        account.setIsActive(true);
        account.setNormalBalance(AccountClassifier.normalBalanceFor(account.getAccountType()));
        account.setFinancialStatementClass(AccountClassifier.financialStatementClassFor(code));
        account.setIsSelectable(true);
        chartOfAccountRepository.save(account);
        return code;
    }
}
