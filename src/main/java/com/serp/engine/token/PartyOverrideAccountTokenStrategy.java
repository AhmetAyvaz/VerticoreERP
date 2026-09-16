package com.serp.engine.token;

import com.serp.domain.common.PartyType;
import com.serp.engine.PostingContext;
import com.serp.service.AccountMappingResolverService;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 - {@code {PARTY_ACCOUNT}} token'ıyla İSİM ÇAKIŞMASINI
 * önlemek için farklı isimlendirildi ({@code {PARTY_ACCOUNT}} zaten var ama tamamen farklı,
 * extraFields'tan sabit bir değer okuyan kırık bir token - bkz. PartyAccountTokenStrategy).
 *
 * <p>VAT'ın "taban kod token adının içinde" deseni taklit edilir ({@code
 * {VAT_SUBACCOUNT_600}} gibi) - {@link AccountTokenResolverStrategy#resolve(PostingContext)} ham
 * token string'ini almadığından, taban kod (120.01/320.01) ayrı bir dinamik parametre yerine bu
 * abstract sınıfın alt sınıflarında SABİT olarak gömülüdür.
 *
 * <p>Savunmacı guard: {@code partyType}/{@code partyId} beklenenle uyuşmuyorsa (olağan akışta
 * hiç olmamalı, ama {@link ExtraFieldAccountTokenSupport} gibi throw ETMEZ) taban koda düşer +
 * log.warn - posting hiçbir zaman bu yüzden kırılmaz.
 */
public abstract class PartyOverrideAccountTokenStrategy implements AccountTokenResolverStrategy {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(PartyOverrideAccountTokenStrategy.class);

    private final AccountMappingResolverService accountMappingResolverService;

    protected PartyOverrideAccountTokenStrategy(AccountMappingResolverService accountMappingResolverService) {
        this.accountMappingResolverService = accountMappingResolverService;
    }

    protected abstract String token();

    protected abstract String baseAccountCode();

    protected abstract PartyType expectedPartyType();

    @Override
    public boolean supports(String accountCodeOrToken) {
        return token().equals(accountCodeOrToken);
    }

    @Override
    public String resolve(PostingContext context) {
        if (context.getPartyType() != expectedPartyType() || context.getPartyId() == null) {
            log.warn("{} beklenmedik context ile çağrıldı (partyType={}, partyId={}) - '{}' "
                    + "varsayılan hesabına düşüldü.",
                    token(), context.getPartyType(), context.getPartyId(), baseAccountCode());
            return baseAccountCode();
        }
        return accountMappingResolverService.resolveOverride(
                context.getCompanyId(), expectedPartyType(), context.getPartyId(), baseAccountCode());
    }
}
