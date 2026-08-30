package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAmountStrategySupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class CommissionVatAmountStrategy extends ExtraFieldAmountStrategySupport {

    @Override
    public AmountBasis basis() {
        return AmountBasis.COMMISSION_VAT_AMOUNT;
    }

    @Override
    protected String fieldName() {
        return "commission_vat_amount";
    }
}
