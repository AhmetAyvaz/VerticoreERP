package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ProductAccountRouter;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.amount.AmountBasisResolver;
import java.util.List;

/**
 * bkz. PROGRESS madde 241 / madde 235/239 - ürün/kategori bazlı override'ı olan bir TDHP tabanı
 * (600/621/153) için satır üretir. Hesap çözümlemesi TAMAMEN {@link ProductAccountRouter}'a
 * delege edilir (madde 235'ten beri değişmeyen, test edilmiş yönlendirici - burada YENİDEN
 * YAZILMAZ); kırılım yoksa router'ın kendi güvenli KDV-oranı formülüne düşüşü aynen çalışır.
 */
public final class ProductSubAccountComponent extends AbstractAmountGatedComponent {

    private final String tdhpBase;
    private final PostingSide side;
    private final ProductAccountRouter productAccountRouter;

    public ProductSubAccountComponent(
            String tdhpBase,
            PostingSide side,
            AmountBasis basis,
            AmountBasisResolver amountBasisResolver,
            ProductAccountRouter productAccountRouter) {
        super(basis, amountBasisResolver);
        this.tdhpBase = tdhpBase;
        this.side = side;
        this.productAccountRouter = productAccountRouter;
    }

    @Override
    public List<ResolvedPostingLine> contribute(PostingContext context) {
        return productAccountRouter.route("{PRODUCT_SUBACCOUNT_" + tdhpBase + "}", side, basis, context);
    }
}
