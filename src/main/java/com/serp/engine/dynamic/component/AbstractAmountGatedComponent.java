package com.serp.engine.dynamic.component;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.dynamic.PostingComponent;

/**
 * bkz. PROGRESS madde 241 - HER bileşenin ortak tetikleyici mantığı: kendi {@link AmountBasis}'i
 * (ör. COST_TOTAL, VAT_TOTAL, SPECIAL_TAX_TOTAL...) sıfırdan farklıysa devreye girer. Tutar
 * çözümlemesi zaten var olan {@link AmountBasisResolver}'a (17 isimlendirilmiş strateji, madde
 * 114/132/135'ten beri test edilmiş) delege edilir - burada YENİ bir tutar-okuma mantığı
 * YAZILMAZ.
 */
public abstract class AbstractAmountGatedComponent implements PostingComponent {

    protected final AmountBasis basis;
    protected final AmountBasisResolver amountBasisResolver;

    protected AbstractAmountGatedComponent(AmountBasis basis, AmountBasisResolver amountBasisResolver) {
        this.basis = basis;
        this.amountBasisResolver = amountBasisResolver;
    }

    @Override
    public boolean appliesTo(PostingContext context) {
        return amountBasisResolver.resolve(basis, context).signum() != 0;
    }
}
