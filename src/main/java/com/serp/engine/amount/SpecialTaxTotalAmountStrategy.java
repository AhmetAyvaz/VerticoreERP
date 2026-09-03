package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV/ÖİV toplamı (600 → 360.05 reklasifikasyonu). */
@Component
public class SpecialTaxTotalAmountStrategy implements AmountBasisStrategy {

    @Override
    public AmountBasis basis() {
        return AmountBasis.SPECIAL_TAX_TOTAL;
    }

    @Override
    public BigDecimal resolve(PostingContext context) {
        return context.getSpecialTaxTotal();
    }
}
