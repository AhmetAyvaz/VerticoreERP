package com.serp.engine.token;

import com.serp.domain.common.PartyType;
import com.serp.service.AccountMappingResolverService;
import org.springframework.stereotype.Component;

/** {@code {PARTY_OVERRIDE_ACCOUNT_120}} -&gt; bkz. {@link PartyOverrideAccountTokenStrategy}. */
@Component
public class CustomerOverrideAccountTokenStrategy extends PartyOverrideAccountTokenStrategy {

    public static final String TOKEN = "{PARTY_OVERRIDE_ACCOUNT_120}";
    public static final String BASE_ACCOUNT_CODE = "120.01";

    public CustomerOverrideAccountTokenStrategy(AccountMappingResolverService accountMappingResolverService) {
        super(accountMappingResolverService);
    }

    @Override
    protected String token() {
        return TOKEN;
    }

    @Override
    protected String baseAccountCode() {
        return BASE_ACCOUNT_CODE;
    }

    @Override
    protected PartyType expectedPartyType() {
        return PartyType.CUSTOMER;
    }
}
