package com.serp.engine.token;

import com.serp.engine.PostingContext;
import com.serp.service.CashBankAccountResolverService;
import org.springframework.stereotype.Component;

/**
 * {DEFAULT_CASH_ACCOUNT} -&gt; kaynak belgenin source alanina gore cozumlenir
 * (bkz. serp-spec.md SS9.3).
 */
@Component
public class DefaultCashAccountTokenStrategy implements AccountTokenResolverStrategy {

    public static final String TOKEN = "{DEFAULT_CASH_ACCOUNT}";

    private final CashBankAccountResolverService cashBankAccountResolverService;

    public DefaultCashAccountTokenStrategy(CashBankAccountResolverService cashBankAccountResolverService) {
        this.cashBankAccountResolverService = cashBankAccountResolverService;
    }

    @Override
    public boolean supports(String accountCodeOrToken) {
        return TOKEN.equals(accountCodeOrToken);
    }

    @Override
    public String resolve(PostingContext context) {
        return cashBankAccountResolverService
                .resolveSalesCashAccount(context.getCompanyId(), context.getSource())
                .getAccountCode();
    }
}
