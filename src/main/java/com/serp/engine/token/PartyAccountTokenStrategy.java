package com.serp.engine.token;

import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAccountTokenSupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class PartyAccountTokenStrategy extends ExtraFieldAccountTokenSupport {

    public static final String TOKEN = "{PARTY_ACCOUNT}";

    @Override
    protected String token() {
        return TOKEN;
    }

    @Override
    protected String fieldName() {
        return "party_account_code";
    }
}
