package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.token.AccountFieldGuidance;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 - hesap kodu ÇAĞIRAN servis tarafından ÖNCEDEN çözülüp
 * {@code extraFields}'e yazılmış bir bileşen (bugünkü {@code {PARTY_ACCOUNT}}/
 * {@code {SELECTED_CASH_ACCOUNT}} gibi "extraFields'tan okuyan" token'ların karşılığı - bkz.
 * {@code ExtraFieldAccountTokenSupport}). Motor burada YENİ bir yönlendirme mantığı YAZMAZ,
 * çağıranın (ör. {@code FxRevaluationService}, zaten {@code AccountMappingResolverService}'i
 * kullanarak) çözdüğü değeri OLDUĞU GİBİ satıra taşır.
 */
public final class ExtraFieldAccountComponent extends AbstractAmountGatedComponent {

    private final String accountFieldName;
    private final PostingSide side;

    public ExtraFieldAccountComponent(
            String accountFieldName, PostingSide side, AmountBasis basis, AmountBasisResolver amountBasisResolver) {
        super(basis, amountBasisResolver);
        this.accountFieldName = accountFieldName;
        this.side = side;
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        // bkz. SourceAccountTokenStrategy/TargetAccountTokenStrategy - eski token'lar bu alan
        // BOŞSA GÜRÜLTÜLÜ şekilde (IllegalStateException) patlıyor ("null" hesap koduyla sessizce
        // yanlış bir yevmiye satırı üretmek yerine) - AYNI davranış burada da korunuyor.
        Object accountCode = context.getField(accountFieldName);
        if (accountCode == null || accountCode.toString().isBlank()) {
            throw new IllegalStateException(AccountFieldGuidance.describe(accountFieldName)
                    + " (teknik: extraFields." + accountFieldName + ", olay: " + context.getEventType() + ")");
        }
        return List.of(new ResolvedPostingLine(accountCode.toString(), side, amountBasisResolver.resolve(basis, context)));
    }
}
