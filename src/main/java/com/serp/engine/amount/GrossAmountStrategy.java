package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAmountStrategySupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class GrossAmountStrategy extends ExtraFieldAmountStrategySupport {

    @Override
    public AmountBasis basis() {
        return AmountBasis.GROSS_AMOUNT;
    }

    @Override
    protected String fieldName() {
        return "gross_amount";
    }
}
