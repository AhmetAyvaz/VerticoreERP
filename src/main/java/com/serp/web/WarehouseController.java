package com.serp.web;

import com.serp.domain.inventory.Warehouse;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.WarehouseService;
import com.serp.web.dto.WarehouseDto;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS3.3 (Depo Listesi) ve GÖREV bölüm 4 (Depo Modülü Refactoring). */
@RestController
@RequestMapping("/api/inventory/warehouses")
public class WarehouseController {

    private final WarehouseRepository warehouseRepository;
    private final WarehouseService warehouseService;

    public WarehouseController(WarehouseRepository warehouseRepository, WarehouseService warehouseService) {
        this.warehouseRepository = warehouseRepository;
        this.warehouseService = warehouseService;
    }

    @GetMapping
    public List<WarehouseDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return warehouseRepository.findAll().stream()
                .filter(w -> companyId.equals(w.getCompanyId()) && !Boolean.TRUE.equals(w.getIsDeleted()))
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    public WarehouseDto create(@RequestBody WarehouseDto request) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(warehouseService.create(companyId, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<WarehouseDto> get(@PathVariable Long id) {
        return warehouseRepository.findById(id).map(w -> ResponseEntity.ok(toDto(w))).orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    public WarehouseDto update(@PathVariable Long id, @RequestBody WarehouseDto request) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(warehouseService.update(companyId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean force) {
        Long companyId = CurrentUser.get().companyId();
        warehouseService.delete(companyId, id, force);
        return ResponseEntity.noContent().build();
    }

    private WarehouseDto toDto(Warehouse warehouse) {
        WarehouseDto dto = new WarehouseDto();
        dto.setId(warehouse.getId());
        dto.setCompanyId(warehouse.getCompanyId());
        dto.setWarehouseName(warehouse.getWarehouseName());
        dto.setWarehouseType(warehouse.getWarehouseType().name());
        dto.setWarehouseCode(warehouse.getWarehouseCode());
        dto.setAddress(warehouse.getAddress());
        dto.setResponsibleName(warehouse.getResponsibleName());
        dto.setResponsiblePhone(warehouse.getResponsiblePhone());
        dto.setResponsibleEmail(warehouse.getResponsibleEmail());
        dto.setIsDefault(warehouse.getIsDefault());
        dto.setIsActive(warehouse.getIsActive());
        return dto;
    }
}
