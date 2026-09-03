package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 132 FAZ A - tevkif edilen toplam KDV. */
@Component
public class WithholdingVatTotalAmountStrategy implements AmountBasisStrategy {
    @Override public AmountBasis basis() { return AmountBasis.WITHHOLDING_VAT_TOTAL; }
    @Override public BigDecimal resolve(PostingContext context) {
        return context.getWithholdingVatTotal() == null ? BigDecimal.ZERO : context.getWithholdingVatTotal();
    }
}
