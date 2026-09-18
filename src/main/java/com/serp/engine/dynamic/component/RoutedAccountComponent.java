package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.amount.AmountBasisResolver;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 / {@link AccountLineRouter} - {@code VatRateAccountRouter}/{@code
 * SpecialTaxAccountRouter} gibi kırılım tabanlı (birden fazla yevmiye satırına bölünebilen)
 * router'lara delege eden GENEL bileşen. {@link ProductSubAccountComponent} ile AYNI fikir,
 * ama ProductAccountRouter'a ÖZEL DEĞİL - HERHANGİ bir {@link AccountLineRouter} ile çalışır.
 */
public final class RoutedAccountComponent extends AbstractAmountGatedComponent {

    private final String rawAccountCodeOrToken;
    private final PostingSide side;
    private final AccountLineRouter router;

    public RoutedAccountComponent(
            String rawAccountCodeOrToken,
            PostingSide side,
            AmountBasis basis,
            AmountBasisResolver amountBasisResolver,
            AccountLineRouter router) {
        super(basis, amountBasisResolver);
        this.rawAccountCodeOrToken = rawAccountCodeOrToken;
        this.side = side;
        this.router = router;
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        return router.route(rawAccountCodeOrToken, side, basis, context);
    }
}
