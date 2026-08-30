package com.serp.engine.token;

import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAccountTokenSupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class SelectedCommissionExpenseAccountTokenStrategy extends ExtraFieldAccountTokenSupport {

    public static final String TOKEN = "{SELECTED_COMMISSION_EXPENSE_ACCOUNT}";

    @Override
    protected String token() {
        return TOKEN;
    }

    @Override
    protected String fieldName() {
        return "commission_expense_account_code";
    }
}
