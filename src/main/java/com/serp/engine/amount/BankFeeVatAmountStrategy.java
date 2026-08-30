package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import org.springframework.stereotype.Component;

/** bkz. {@link ExtraFieldAmountStrategySupport} - PROGRESS madde 114 bölüm 4. */
@Component
public class BankFeeVatAmountStrategy extends ExtraFieldAmountStrategySupport {

    @Override
    public AmountBasis basis() {
        return AmountBasis.BANK_FEE_VAT_AMOUNT;
    }

    @Override
    protected String fieldName() {
        return "bank_fee_vat_amount";
    }
}
