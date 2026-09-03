package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 132 FAZ A - vat_total - tevkif KDV (satıcının gerçek 391 yükümlülüğü). */
@Component
public class VatMinusWithholdingAmountStrategy implements AmountBasisStrategy {
    @Override public AmountBasis basis() { return AmountBasis.VAT_MINUS_WITHHOLDING; }
    @Override public BigDecimal resolve(PostingContext context) {
        BigDecimal vat = context.getVatTotal() == null ? BigDecimal.ZERO : context.getVatTotal();
        BigDecimal w = context.getWithholdingVatTotal() == null ? BigDecimal.ZERO : context.getWithholdingVatTotal();
        return vat.subtract(w);
    }
}
