package com.serp.engine.token;

import com.serp.engine.PostingContext;
import com.serp.service.CashBankAccountResolverService;
import org.springframework.stereotype.Component;

/** {DEFAULT_PAYMENT_ACCOUNT} -&gt; kartta 'Peşin Alış Ödemesi' varsayılan kullanımı işaretli Kasa/Banka'ya cozumlenir (bkz. serp-spec.md SS9.3). */
@Component
public class DefaultPaymentAccountTokenStrategy implements AccountTokenResolverStrategy {

    public static final String TOKEN = "{DEFAULT_PAYMENT_ACCOUNT}";

    private final CashBankAccountResolverService cashBankAccountResolverService;

    public DefaultPaymentAccountTokenStrategy(CashBankAccountResolverService cashBankAccountResolverService) {
        this.cashBankAccountResolverService = cashBankAccountResolverService;
    }

    @Override
    public boolean supports(String accountCodeOrToken) {
        return TOKEN.equals(accountCodeOrToken);
    }

    @Override
    public String resolve(PostingContext context) {
        return cashBankAccountResolverService
                .resolvePurchasePaymentAccount(context.getCompanyId())
                .getAccountCode();
    }
}
