package com.serp.web;

import com.serp.domain.vansales.Vehicle;
import com.serp.repository.VehicleRepository;
import com.serp.security.CurrentUser;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.VehicleDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.9 (Arac/Rota Tanimlama Sayfasi), SS0.1/SS1/SS4/SS13. */
@RestController
@RequestMapping("/api/sales/vehicles")
public class VehicleController {

    private static final String SCREEN_KEY = "sales.vehicles.form";

    private final VehicleRepository vehicleRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;

    public VehicleController(VehicleRepository vehicleRepository, FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.vehicleRepository = vehicleRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    @GetMapping
    public List<VehicleDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return vehicleRepository.findAll().stream()
                .filter(v -> companyId.equals(v.getCompanyId()) && Boolean.TRUE.equals(v.getIsActive()))
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    public VehicleDto create(@RequestBody VehicleDto request) {
        Long companyId = CurrentUser.get().companyId();
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "plate_number", request.getPlateNumber() == null ? "" : request.getPlateNumber(),
                        "warehouse_id", request.getWarehouseId() == null ? "" : request.getWarehouseId()));

        Vehicle vehicle = new Vehicle();
        vehicle.setCompanyId(companyId);
        vehicle.setPlateNumber(request.getPlateNumber());
        vehicle.setDriverUserId(request.getDriverUserId());
        vehicle.setWarehouseId(request.getWarehouseId());
        vehicle.setIsActive(true);
        return toDto(vehicleRepository.save(vehicle));
    }

    private VehicleDto toDto(Vehicle vehicle) {
        VehicleDto dto = new VehicleDto();
        dto.setId(vehicle.getId());
        dto.setCompanyId(vehicle.getCompanyId());
        dto.setPlateNumber(vehicle.getPlateNumber());
        dto.setDriverUserId(vehicle.getDriverUserId());
        dto.setWarehouseId(vehicle.getWarehouseId());
        dto.setIsActive(vehicle.getIsActive());
        return dto;
    }
}
