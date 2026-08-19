package com.serp.engine.token;

import com.serp.engine.PostingContext;

/**
 * posting_rule_lines.account_code alanindaki cozumlenebilir token'lar icin
 * bir Strategy (orn. {DEFAULT_CASH_ACCOUNT}, {DEFAULT_PAYMENT_ACCOUNT} -
 * bkz. serp-spec.md SS9.3). Sabit TDHP kodlari (orn. 120.01) hicbir stratejiye
 * eslesmez ve oldugu gibi kullanilir.
 */
public interface AccountTokenResolverStrategy {

    boolean supports(String accountCodeOrToken);

    /** Token'i, kaynak belgenin kasa/banka hesabinin TDHP account_code'una cozumler. */
    String resolve(PostingContext context);
}
