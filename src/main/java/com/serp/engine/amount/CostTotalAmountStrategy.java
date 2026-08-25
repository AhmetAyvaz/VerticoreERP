package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
 * EKRANLARI REFACTORING" master prompt bölüm 4 - STMM Ters Kaydı (153/621, V44). */
@Component
public class CostTotalAmountStrategy implements AmountBasisStrategy {

    @Override
    public AmountBasis basis() {
        return AmountBasis.COST_TOTAL;
    }

    @Override
    public BigDecimal resolve(PostingContext context) {
        return context.getCostTotal();
    }
}
