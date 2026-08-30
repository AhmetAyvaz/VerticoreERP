package com.serp.engine.token;

import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAccountTokenSupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class BankFeeExpenseAccountTokenStrategy extends ExtraFieldAccountTokenSupport {

    public static final String TOKEN = "{BANK_FEE_EXPENSE_ACCOUNT}";

    @Override
    protected String token() {
        return TOKEN;
    }

    @Override
    protected String fieldName() {
        return "bank_fee_expense_account_code";
    }
}
