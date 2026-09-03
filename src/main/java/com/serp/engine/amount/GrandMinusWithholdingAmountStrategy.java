package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 132 FAZ A - grand_total - tevkif KDV. */
@Component
public class GrandMinusWithholdingAmountStrategy implements AmountBasisStrategy {
    @Override public AmountBasis basis() { return AmountBasis.GRAND_MINUS_WITHHOLDING; }
    @Override public BigDecimal resolve(PostingContext context) {
        BigDecimal grand = context.getGrandTotal() == null ? BigDecimal.ZERO : context.getGrandTotal();
        BigDecimal w = context.getWithholdingVatTotal() == null ? BigDecimal.ZERO : context.getWithholdingVatTotal();
        return grand.subtract(w);
    }
}
