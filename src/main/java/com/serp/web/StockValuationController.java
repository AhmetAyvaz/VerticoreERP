package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.StockCostService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009 / TC-EKRAN-019]) - Stok Değerleme Raporu
 * (INV_VALUATION_METHOD: FIFO / hareketli ağırlıklı ortalama / son alış). */
@RestController
@RequestMapping("/api/inventory/stock-valuation")
public class StockValuationController {

    private final StockCostService stockCostService;

    public StockValuationController(StockCostService stockCostService) {
        this.stockCostService = stockCostService;
    }

    @GetMapping
    public Map<String, Object> valuation() {
        Long companyId = CurrentUser.get().companyId();
        List<StockCostService.ValuationRow> rows = stockCostService.valuation(companyId);
        BigDecimal total = rows.stream().map(StockCostService.ValuationRow::totalValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return Map.of(
                "method", stockCostService.method(companyId),
                "rows", rows.stream().map(r -> Map.of(
                        "productId", r.productId(),
                        "stockCode", r.stockCode() == null ? "" : r.stockCode(),
                        "productName", r.productName() == null ? "" : r.productName(),
                        "quantity", r.quantity(),
                        "unitCost", r.unitCost(),
                        "totalValue", r.totalValue())).toList(),
                "totalValue", total);
    }
}
