package com.serp.engine.token;

import com.serp.domain.common.PartyType;
import com.serp.service.AccountMappingResolverService;
import org.springframework.stereotype.Component;

/** {@code {PARTY_OVERRIDE_ACCOUNT_320}} -&gt; bkz. {@link PartyOverrideAccountTokenStrategy}. */
@Component
public class SupplierOverrideAccountTokenStrategy extends PartyOverrideAccountTokenStrategy {

    public static final String TOKEN = "{PARTY_OVERRIDE_ACCOUNT_320}";
    public static final String BASE_ACCOUNT_CODE = "320.01";

    public SupplierOverrideAccountTokenStrategy(AccountMappingResolverService accountMappingResolverService) {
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
        return PartyType.SUPPLIER;
    }
}
