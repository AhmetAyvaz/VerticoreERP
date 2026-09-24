package com.serp.web;

import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.vansales.Vehicle;
import com.serp.domain.vansales.VehicleLoading;
import com.serp.domain.vansales.VehicleLoadingItem;
import com.serp.repository.VehicleLoadingRepository;
import com.serp.repository.VehicleRepository;
import com.serp.security.CurrentUser;
import com.serp.service.StockMovementService;
import com.serp.web.dto.VehicleLoadingRequest;
import java.time.LocalDateTime;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * bkz. serp-spec.md SS1.10 (Arac Stok Yukleme). Onaylaninca ana depodan
 * cikis, arac (sanal) deposuna giris kaydi olusur (ARAC_YUKLEME).
 */
@RestController
@RequestMapping("/api/sales/vehicle-loading")
public class VehicleLoadingController {

    private final VehicleLoadingRepository vehicleLoadingRepository;
    private final VehicleRepository vehicleRepository;
    private final StockMovementService stockMovementService;

    public VehicleLoadingController(
            VehicleLoadingRepository vehicleLoadingRepository,
            VehicleRepository vehicleRepository,
            StockMovementService stockMovementService) {
        this.vehicleLoadingRepository = vehicleLoadingRepository;
        this.vehicleRepository = vehicleRepository;
        this.stockMovementService = stockMovementService;
    }

    @PostMapping
    @Transactional
    public VehicleLoading create(@RequestBody VehicleLoadingRequest request) {
        Long companyId = CurrentUser.get().companyId();
        Vehicle vehicle = vehicleRepository
                .findById(request.getVehicleId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Arac bulunamadı"));
        if (vehicle.getWarehouseId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Aracin sanal deposu tanımlı değil");
        }

        VehicleLoading loading = new VehicleLoading();
        loading.setCompanyId(companyId);
        loading.setVehicleId(request.getVehicleId());
        loading.setSourceWarehouseId(request.getSourceWarehouseId());
        loading.setLoadDate(request.getLoadDate() == null ? java.time.LocalDate.now() : request.getLoadDate());
        loading.setCreatedBy(CurrentUser.get().userId());
        loading.setCreatedAt(LocalDateTime.now());
        for (VehicleLoadingRequest.Item itemReq : request.getItems()) {
            VehicleLoadingItem item = new VehicleLoadingItem();
            item.setProductId(itemReq.getProductId());
            item.setQuantity(itemReq.getQuantity());
            item.setVehicleLoading(loading);
            loading.getItems().add(item);
        }
        VehicleLoading saved = vehicleLoadingRepository.save(loading);

        for (VehicleLoadingItem item : saved.getItems()) {
            stockMovementService.recordOut(
                    companyId,
                    item.getProductId(),
                    request.getSourceWarehouseId(),
                    StockMovementType.ARAC_YUKLEME,
                    saved.getId(),
                    item.getQuantity(),
                    null);
            stockMovementService.recordIn(
                    companyId,
                    item.getProductId(),
                    vehicle.getWarehouseId(),
                    StockMovementType.ARAC_YUKLEME,
                    saved.getId(),
                    item.getQuantity(),
                    null);
        }
        return saved;
    }
}
