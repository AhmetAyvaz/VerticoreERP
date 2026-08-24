package com.serp.web;

import com.serp.domain.logistics.Driver;
import com.serp.repository.DriverRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DriverService;
import com.serp.web.dto.DriverDto;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
 * Architecture" master prompt bölüm 6 - Şoför Kartı Yönetimi (`/inventory/drivers`). */
@RestController
@RequestMapping("/api/inventory/drivers")
public class DriverController {

    private final DriverService driverService;
    private final DriverRepository driverRepository;

    public DriverController(DriverService driverService, DriverRepository driverRepository) {
        this.driverService = driverService;
        this.driverRepository = driverRepository;
    }

    @GetMapping
    public List<DriverDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return driverService.list(companyId).stream().map(DriverController::toDto).toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<DriverDto> get(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return driverRepository
                .findById(id)
                .filter(d -> companyId.equals(d.getCompanyId()) && !Boolean.TRUE.equals(d.getIsDeleted()))
                .map(d -> ResponseEntity.ok(toDto(d)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<DriverDto> create(@RequestBody DriverDto request) {
        var user = CurrentUser.get();
        Driver saved = driverService.create(user.companyId(), user.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PutMapping("/{id}")
    public DriverDto update(@PathVariable Long id, @RequestBody DriverDto request) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(driverService.update(companyId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        driverService.softDelete(companyId, id);
        return ResponseEntity.noContent().build();
    }

    private static DriverDto toDto(Driver d) {
        DriverDto dto = new DriverDto();
        dto.setId(d.getId());
        dto.setDriverFullName(d.getDriverFullName());
        dto.setDriverNationalId(d.getDriverNationalId());
        dto.setDefaultPlate(d.getDefaultPlate());
        dto.setCarrierType(d.getCarrierType() == null ? null : d.getCarrierType().name());
        dto.setCarrierTitle(d.getCarrierTitle());
        dto.setCarrierTaxOrNationalId(d.getCarrierTaxOrNationalId());
        dto.setIsActive(d.getIsActive());
        return dto;
    }
}
