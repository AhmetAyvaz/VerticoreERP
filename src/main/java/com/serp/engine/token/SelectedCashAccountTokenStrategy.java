package com.serp.engine.token;

import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAccountTokenSupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class SelectedCashAccountTokenStrategy extends ExtraFieldAccountTokenSupport {

    public static final String TOKEN = "{SELECTED_CASH_ACCOUNT}";

    @Override
    protected String token() {
        return TOKEN;
    }

    @Override
    protected String fieldName() {
        return "selected_account_code";
    }
}
