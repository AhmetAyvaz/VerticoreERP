package com.serp.web;

import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.WarehouseDto;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS3.3 (Depo/Sanal Depo Listesi). */
@RestController
@RequestMapping("/api/inventory/warehouses")
public class WarehouseController {

    private final WarehouseRepository warehouseRepository;

    public WarehouseController(WarehouseRepository warehouseRepository) {
        this.warehouseRepository = warehouseRepository;
    }

    @GetMapping
    public List<WarehouseDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return warehouseRepository.findAll().stream()
                .filter(w -> companyId.equals(w.getCompanyId()))
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    public WarehouseDto create(@RequestBody WarehouseDto request) {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(CurrentUser.get().companyId());
        warehouse.setWarehouseName(request.getWarehouseName());
        warehouse.setWarehouseType(
                request.getWarehouseType() == null ? WarehouseType.FIXED : WarehouseType.valueOf(request.getWarehouseType()));
        return toDto(warehouseRepository.save(warehouse));
    }

    @GetMapping("/{id}")
    public ResponseEntity<WarehouseDto> get(@PathVariable Long id) {
        return warehouseRepository.findById(id).map(w -> ResponseEntity.ok(toDto(w))).orElse(ResponseEntity.notFound().build());
    }

    private WarehouseDto toDto(Warehouse warehouse) {
        WarehouseDto dto = new WarehouseDto();
        dto.setId(warehouse.getId());
        dto.setCompanyId(warehouse.getCompanyId());
        dto.setWarehouseName(warehouse.getWarehouseName());
        dto.setWarehouseType(warehouse.getWarehouseType().name());
        return dto;
    }
}
