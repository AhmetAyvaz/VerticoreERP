package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.amount.AmountBasisResolver;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 - sabit (şirket-çapında, TDHP'de literal) bir hesap koduna sabit bir
 * tarafta, belirli bir {@link AmountBasis} tutarında tek satır üreten genel amaçlı bileşen.
 * Bugünkü Yevmiye Otomasyonu'ndaki "literal hesap kodlu" satırların (ör. 689.05, 679.02, 500.01,
 * 100.01, 335.01...) karşılığı.
 */
public final class FixedAccountComponent extends AbstractAmountGatedComponent {

    private final String accountCode;
    private final PostingSide side;

    public FixedAccountComponent(
            String accountCode, PostingSide side, AmountBasis basis, AmountBasisResolver amountBasisResolver) {
        super(basis, amountBasisResolver);
        this.accountCode = accountCode;
        this.side = side;
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        return List.of(new ResolvedPostingLine(accountCode, side, amountBasisResolver.resolve(basis, context)));
    }
}
