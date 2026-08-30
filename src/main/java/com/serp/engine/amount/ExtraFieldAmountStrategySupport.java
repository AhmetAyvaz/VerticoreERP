package com.serp.engine.amount;

import com.serp.engine.PostingContext;
import java.math.BigDecimal;

/**
 * bkz. PROGRESS madde 114 bölüm 4 - Tahsilat/Ödeme kural motoru "tam rip-out". Tutar
 * bazları (GROSS_AMOUNT, NET_CASH_AMOUNT, komisyon/masraf, OFFSET_AMOUNT) PostingContext'in
 * {@code extraFields} haritasından okunur; PaymentController/BalanceOffsetController bu
 * değerleri {@link java.math.BigDecimal} olarak yazar.
 */
abstract class ExtraFieldAmountStrategySupport implements AmountBasisStrategy {

    protected abstract String fieldName();

    @Override
    public BigDecimal resolve(PostingContext context) {
        Object value = context.getField(fieldName());
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        return new BigDecimal(value.toString());
    }
}
