package com.serp.engine.token;

import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAccountTokenSupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class BankFeeVatAccountTokenStrategy extends ExtraFieldAccountTokenSupport {

    public static final String TOKEN = "{BANK_FEE_VAT_ACCOUNT}";

    @Override
    protected String token() {
        return TOKEN;
    }

    @Override
    protected String fieldName() {
        return "bank_fee_vat_account_code";
    }
}
