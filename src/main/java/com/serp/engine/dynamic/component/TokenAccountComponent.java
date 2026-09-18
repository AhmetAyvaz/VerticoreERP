package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.token.AccountCodeResolver;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 - {@link AccountCodeResolver}'a (bugünkü Yevmiye Otomasyonu'nun HER
 * "basit" - kırılım GEREKTİRMEYEN - token'ını çözen genel dispatcher: {@code
 * {PARTY_OVERRIDE_ACCOUNT_120}}/{@code {PARTY_OVERRIDE_ACCOUNT_320}}/{@code {PARTY_ACCOUNT}}/
 * {@code {SELECTED_CASH_ACCOUNT}}/{@code {SOURCE_ACCOUNT}}/{@code {TARGET_ACCOUNT}}/{@code
 * {DEFAULT_CASH_ACCOUNT}}/{@code {DEFAULT_PAYMENT_ACCOUNT}}/komisyon token'ları HEPSİ - ve
 * tanımadığı bir string'i OLDUĞU GİBİ (zaten literal bir TDHP kodu) döner) delege eden GENEL
 * bileşen. {@link FixedAccountComponent}/{@link ExtraFieldAccountComponent}'ten FARKI: bu ikisi
 * (zaten test edilmiş, DOKUNULMAYAN) DAR/açık ({@code accountCode} ya da tek bir extraField adı)
 * iken, bu bileşen `posting_rule_lines.account_code` sütununun TAŞIDIĞI HERHANGİ bir değeri
 * (literal veya token, hangisi olduğunu BİLMEDEN) doğrudan motorun kendi çözücüsüne sorar - Cari
 * Hesap Bağlantısı gibi ÖNCEDEN kayıtlı bir {@code AccountTokenResolverStrategy}'si olan YENİ
 * token'lar için TEKRAR kod yazmamak amacıyla tercih edilir.
 */
public final class TokenAccountComponent extends AbstractAmountGatedComponent {

    private final String rawAccountCodeOrToken;
    private final PostingSide side;
    private final AccountCodeResolver accountCodeResolver;

    public TokenAccountComponent(
            String rawAccountCodeOrToken,
            PostingSide side,
            AmountBasis basis,
            AmountBasisResolver amountBasisResolver,
            AccountCodeResolver accountCodeResolver) {
        super(basis, amountBasisResolver);
        this.rawAccountCodeOrToken = rawAccountCodeOrToken;
        this.side = side;
        this.accountCodeResolver = accountCodeResolver;
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        String accountCode = accountCodeResolver.resolve(rawAccountCodeOrToken, context);
        return List.of(new ResolvedPostingLine(accountCode, side, amountBasisResolver.resolve(basis, context)));
    }
}
