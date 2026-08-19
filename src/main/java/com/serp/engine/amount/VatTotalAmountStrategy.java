package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
public class VatTotalAmountStrategy implements AmountBasisStrategy {

    @Override
    public AmountBasis basis() {
        return AmountBasis.VAT_TOTAL;
    }

    @Override
    public BigDecimal resolve(PostingContext context) {
        return context.getVatTotal();
    }
}
