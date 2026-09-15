package com.serp.web;

import com.serp.domain.inventory.Warehouse;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.NumeratorService;
import com.serp.service.WarehouseService;
import com.serp.web.dto.WarehouseDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS3.3 (Depo Listesi) ve GÖREV bölüm 1 (madde 46) - Depo Modülü Tam Sayfa
 * Refactoring ve Numaratör Entegrasyonu. */
@RestController
@RequestMapping("/api/inventory/warehouses")
public class WarehouseController {

    private final WarehouseRepository warehouseRepository;
    private final WarehouseService warehouseService;
    private final NumeratorService numeratorService;

    public WarehouseController(WarehouseRepository warehouseRepository, WarehouseService warehouseService, NumeratorService numeratorService) {
        this.warehouseRepository = warehouseRepository;
        this.warehouseService = warehouseService;
        this.numeratorService = numeratorService;
    }

    /** bkz. GÖREV bölüm 1 (madde 46) - Depo Kodu artık manuel girilmez, Numaratör
     * Yönetimi'ndeki WAREHOUSE_CODE şablonundan asenkron üretilir (bkz.
     * WarehouseFormPage.tsx - ürün Sistem Barkodu üretimindeki (madde 45) AYNI
     * "salt sayaç tüketen, henüz hiçbir kayda YAZILMAYAN" desen - gerçek satır
     * ancak Kaydet'e basılınca `warehouseService.create()` ile yazılır). Kategori
     * gibi bir bağımlılığı olmadığından `categoryId=null` geçilir. */
    @PostMapping("/generate-code")
    public Map<String, String> generateCode() {
        Long companyId = CurrentUser.get().companyId();
        String code = numeratorService.generate(companyId, NumeratorObjectType.WAREHOUSE_CODE, null);
        return Map.of("warehouseCode", code);
    }

    @GetMapping
    public List<WarehouseDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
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
        dto.setAddressCountry(warehouse.getAddressCountry());
        dto.setAddressCity(warehouse.getAddressCity());
        dto.setAddressDistrict(warehouse.getAddressDistrict());
        dto.setAddressNeighborhood(warehouse.getAddressNeighborhood());
        dto.setAddressFull(warehouse.getAddressFull());
        dto.setAddressPostalCode(warehouse.getAddressPostalCode());
        dto.setResponsibleName(warehouse.getResponsibleName());
        dto.setResponsiblePhone(warehouse.getResponsiblePhone());
        dto.setResponsibleEmail(warehouse.getResponsibleEmail());
        dto.setIsDefault(warehouse.getIsDefault());
        dto.setIsActive(warehouse.getIsActive());
        // bkz. PROGRESS madde 141 - WMS Operasyon Kuralları.
        dto.setIsLocationRequired(warehouse.getIsLocationRequired());
        dto.setHasInboundStaging(warehouse.getHasInboundStaging());
        dto.setInboundTriggerType(warehouse.getInboundTriggerType() == null ? null : warehouse.getInboundTriggerType().name());
        dto.setInboundEntryType(warehouse.getInboundEntryType() == null ? null : warehouse.getInboundEntryType().name());
        dto.setHasOutboundStaging(warehouse.getHasOutboundStaging());
        dto.setOutboundTriggerType(warehouse.getOutboundTriggerType() == null ? null : warehouse.getOutboundTriggerType().name());
        return dto;
    }
}
