package com.serp.engine.amount;

import com.serp.domain.accounting.AmountBasis;
import com.serp.engine.PostingContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class AmountBasisResolver {

    private final Map<AmountBasis, AmountBasisStrategy> strategiesByBasis;

    public AmountBasisResolver(List<AmountBasisStrategy> strategies) {
        this.strategiesByBasis =
                strategies.stream().collect(Collectors.toMap(AmountBasisStrategy::basis, Function.identity()));
    }

    public BigDecimal resolve(AmountBasis basis, PostingContext context) {
        AmountBasisStrategy strategy = strategiesByBasis.get(basis);
        if (strategy == null) {
            throw new IllegalArgumentException("Desteklenmeyen amount_basis: " + basis);
        }
        BigDecimal amount = strategy.resolve(context);
        return amount == null ? BigDecimal.ZERO : amount;
    }
}
