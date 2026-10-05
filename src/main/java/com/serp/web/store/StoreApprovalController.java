package com.serp.web.store;

import com.serp.service.StoreApprovalService;
import com.serp.service.StoreApprovalService.Approval;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S8f - bayi içi sipariş onayı (yetki servis katmanında doğrulanır). */
@RestController
@RequestMapping("/api/store/approvals")
public class StoreApprovalController {

    public record DecisionBody(String note) {}

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final StoreApprovalService approvals;

    public StoreApprovalController(StoreContextResolver resolver, StoreRateLimiter limiter, StoreApprovalService approvals) {
        this.resolver = resolver;
        this.limiter = limiter;
        this.approvals = approvals;
    }

    @GetMapping
    public List<Approval> list(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        return approvals.list(c.storefront(), c.principal());
    }

    @PostMapping("/{id}/approve")
    public Approval approve(HttpServletRequest req, @PathVariable Long id) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "approval", 20);
        return approvals.decide(c.storefront(), c.principal(), id, true, null);
    }

    @PostMapping("/{id}/reject")
    public Approval reject(HttpServletRequest req, @PathVariable Long id, @RequestBody DecisionBody b) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "approval", 20);
        return approvals.decide(c.storefront(), c.principal(), id, false, b.note());
    }
}
