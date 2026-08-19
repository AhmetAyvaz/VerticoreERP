package com.serp.engine.token;

import com.serp.engine.PostingContext;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * posting_rule_lines.account_code degerini cozumler: kayitli bir token
 * stratejisine eslesirse onun cozumledigi TDHP kodu, aksi halde deger
 * zaten sabit bir TDHP kodudur ve oldugu gibi donulur.
 */
@Service
public class AccountCodeResolver {

    private final List<AccountTokenResolverStrategy> strategies;

    public AccountCodeResolver(List<AccountTokenResolverStrategy> strategies) {
        this.strategies = strategies;
    }

    public String resolve(String accountCodeOrToken, PostingContext context) {
        return strategies.stream()
                .filter(strategy -> strategy.supports(accountCodeOrToken))
                .findFirst()
                .map(strategy -> strategy.resolve(context))
                .orElse(accountCodeOrToken);
    }
}
