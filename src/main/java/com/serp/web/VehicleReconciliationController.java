package com.serp.web;

import com.serp.domain.vansales.VehicleReconciliation;
import com.serp.security.CurrentUser;
import com.serp.service.VehicleReconciliationService;
import com.serp.web.dto.VehicleReconciliationRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS1.12 (Gun Sonu Arac Mutabakati), SS15 madde 4c. */
@RestController
@RequestMapping("/api/sales/vehicle-reconciliation")
public class VehicleReconciliationController {

    private final VehicleReconciliationService vehicleReconciliationService;

    public VehicleReconciliationController(VehicleReconciliationService vehicleReconciliationService) {
        this.vehicleReconciliationService = vehicleReconciliationService;
    }

    @PostMapping
    public VehicleReconciliation reconcile(@RequestBody VehicleReconciliationRequest request) {
        return vehicleReconciliationService.reconcile(
                CurrentUser.get().companyId(),
                request.getVehicleId(),
                request.getProductId(),
                request.getReconciliationDate(),
                request.getLoadedQuantity(),
                request.getSoldQuantity(),
                request.getReturnedQuantity(),
                CurrentUser.get().userId());
    }
}
