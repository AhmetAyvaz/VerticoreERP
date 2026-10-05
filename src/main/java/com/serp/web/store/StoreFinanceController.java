package com.serp.web.store;

import com.serp.service.StoreFinanceService;
import com.serp.service.StoreFinanceService.StatementLine;
import com.serp.service.StoreFinanceService.Summary;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S8b - bayi finans (yalnız bayi yöneticisi; servis katmanı ayrıca doğrular). */
@RestController
@RequestMapping("/api/store/finance")
public class StoreFinanceController {

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final StoreFinanceService finance;

    public StoreFinanceController(StoreContextResolver resolver, StoreRateLimiter limiter, StoreFinanceService finance) {
        this.resolver = resolver;
        this.limiter = limiter;
        this.finance = finance;
    }

    @GetMapping
    public Summary summary(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "finance", 60);
        return finance.summary(c.storefront(), c.principal());
    }

    @GetMapping("/statement")
    public List<StatementLine> statement(HttpServletRequest req, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "finance", 60);
        return finance.statement(c.storefront(), c.principal(), from, to);
    }
}
