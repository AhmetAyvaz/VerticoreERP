package com.serp.web;

import com.serp.domain.vansales.Vehicle;
import com.serp.repository.VehicleRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.VehicleDto;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.9 (Arac/Rota Tanimlama Sayfasi). */
@RestController
@RequestMapping("/api/sales/vehicles")
public class VehicleController {

    private final VehicleRepository vehicleRepository;

    public VehicleController(VehicleRepository vehicleRepository) {
        this.vehicleRepository = vehicleRepository;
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
        Vehicle vehicle = new Vehicle();
        vehicle.setCompanyId(CurrentUser.get().companyId());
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
