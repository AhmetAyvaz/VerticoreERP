package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 135 ([TC-VERGI-052]) - konaklama vergisi toplamı (600 → 360.06). */
@Component
public class AccommodationTaxTotalAmountStrategy implements AmountBasisStrategy {

    @Override
    public AmountBasis basis() {
        return AmountBasis.ACCOMMODATION_TAX_TOTAL;
    }

    @Override
    public BigDecimal resolve(PostingContext context) {
        return context.getAccommodationTaxTotal();
    }
}
