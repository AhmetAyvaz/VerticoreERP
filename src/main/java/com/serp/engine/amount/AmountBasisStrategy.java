package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;

/** posting_rule_lines.amount_basis degerlerinden her biri icin bir Strategy. */
public interface AmountBasisStrategy {

    AmountBasis basis();

    BigDecimal resolve(PostingContext context);
}
