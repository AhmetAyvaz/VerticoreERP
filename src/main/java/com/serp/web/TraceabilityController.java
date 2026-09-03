package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.TraceabilityService;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 134 FAZ C ([TC-DEPO-002 / TC-MIZAN-009]) - Seri/Lot İzlenebilirlik Matrisi. */
@RestController
@RequestMapping("/api/inventory/traceability")
public class TraceabilityController {

    private final TraceabilityService service;

    public TraceabilityController(TraceabilityService service) {
        this.service = service;
    }

    @GetMapping
    public TraceabilityService.Matrix trace(@RequestParam Long productId,
            @RequestParam(required = false) String lotNo) {
        return service.trace(CurrentUser.get().companyId(), productId, lotNo);
    }
}
