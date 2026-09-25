package com.serp.web.wms;

import com.serp.domain.common.PartyType;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DriverRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DocumentChainService;
import com.serp.service.wms.WmsOutboundService;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 141 FAZ 3 - Sevkiyat Listesi (`/wms/outbound`) veri kaynağı. */
@RestController
@RequestMapping("/api/wms/outbound")
public class WmsOutboundController {

    private final WmsOutboundService service;
    private final WarehouseRepository warehouseRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final DriverRepository driverRepository;
    private final DocumentChainService documentChainService;
    private final com.serp.service.wms.WmsPickingService pickingService;

    public WmsOutboundController(
            WmsOutboundService service,
            WarehouseRepository warehouseRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            DriverRepository driverRepository,
            DocumentChainService documentChainService,
            com.serp.service.wms.WmsPickingService pickingService) {
        this.pickingService = pickingService;
        this.service = service;
        this.warehouseRepository = warehouseRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.driverRepository = driverRepository;
        this.documentChainService = documentChainService;
    }

    @GetMapping
    public List<WmsOutboundHeaderDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return service.list(companyId).stream().map(this::toDto).toList();
    }

    @GetMapping("/{id}")
    public WmsOutboundHeaderDto get(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(service.get(companyId, id));
    }

    @PostMapping
    public WmsOutboundHeaderDto create(@RequestBody WmsOutboundHeaderDto request) {
        var principal = CurrentUser.get();
        WmsOutboundHeader draft = new WmsOutboundHeader();
        draft.setWarehouseId(request.getWarehouseId());
        draft.setPartyType(request.getPartyType() == null || request.getPartyType().isBlank()
                ? null : PartyType.valueOf(request.getPartyType()));
        draft.setPartyId(request.getPartyId());
        draft.setNotes(request.getNotes());
        List<WmsOutboundItem> items = request.getItems() == null ? List.of() : request.getItems().stream().map(i -> {
            WmsOutboundItem it = new WmsOutboundItem();
            it.setProductId(i.getProductId());
            it.setExpectedQty(i.getExpectedQty());
            it.setUnit(i.getUnit());
            it.setLotNo(i.getLotNo());
            return it;
        }).toList();
        WmsOutboundHeader saved = service.create(principal.companyId(), principal.userId(), draft, items,
                request.getRelatedDocumentType(), request.getRelatedDocumentId());
        return toDto(saved);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/dispatch")
    public WmsOutboundHeaderDto dispatch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long driverId = body.get("driverId") == null ? null : Long.valueOf(body.get("driverId").toString());
        String plate = (String) body.get("vehiclePlate");
        return toDto(service.dispatch(companyId, id, driverId, plate));
    }

    @PostMapping("/{id}/cancel")
    public WmsOutboundHeaderDto cancel(@PathVariable Long id) {
        return toDto(service.cancel(CurrentUser.get().companyId(), id));
    }

    // ─────────────────────────────── toplama / paketleme / dalga ───────────────────────────────

    @PostMapping("/{id}/start-picking")
    public WmsOutboundHeaderDto startPicking(@PathVariable Long id) {
        return toDto(pickingService.startPicking(CurrentUser.get().companyId(), id));
    }

    @GetMapping("/{id}/pick-lines")
    public List<Map<String, Object>> pickLines(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return pickingService.pickLines(companyId, id).stream().map(l -> {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("outboundItemId", l.getOutboundItemId());
            m.put("locationId", l.getLocationId());
            m.put("qty", l.getQty());
            m.put("pickedQty", l.getPickedQty());
            m.put("lotNo", l.getLotNo());
            m.put("expiryDate", l.getExpiryDate());
            return m;
        }).toList();
    }

    @PostMapping("/pick-lines/{lineId}/confirm-pick")
    public Map<String, Object> confirmPick(@PathVariable Long lineId, @RequestBody Map<String, Object> body) {
        var line = pickingService.confirmPick(CurrentUser.get().companyId(), lineId, new java.math.BigDecimal(body.get("pickedQty").toString()));
        return Map.of("id", line.getId(), "pickedQty", line.getPickedQty());
    }

    @PostMapping("/{id}/complete-picking")
    public WmsOutboundHeaderDto completePicking(@PathVariable Long id) {
        return toDto(pickingService.completePicking(CurrentUser.get().companyId(), id));
    }

    @GetMapping("/{id}/packages")
    public List<Map<String, Object>> packages(@PathVariable Long id) {
        return pickingService.packages(CurrentUser.get().companyId(), id).stream().map(p -> {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("packageNo", p.getPackageNo());
            m.put("weightKg", p.getWeightKg());
            m.put("notes", p.getNotes());
            m.put("items", p.getItems().stream().map(i -> Map.of("outboundItemId", i.getOutboundItemId(), "qty", i.getQty())).toList());
            return m;
        }).toList();
    }

    /** Gövde: {weightKg?, notes?, items: [{outboundItemId, qty}]}. */
    @PostMapping("/{id}/packages")
    public Map<String, Object> addPackage(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Map<Long, java.math.BigDecimal> qty = new java.util.LinkedHashMap<>();
        for (Object o : (List<?>) body.get("items")) {
            Map<?, ?> row = (Map<?, ?>) o;
            qty.put(Long.valueOf(row.get("outboundItemId").toString()), new java.math.BigDecimal(row.get("qty").toString()));
        }
        java.math.BigDecimal weight = body.get("weightKg") == null || body.get("weightKg").toString().isBlank()
                ? null : new java.math.BigDecimal(body.get("weightKg").toString());
        var pkg = pickingService.addPackage(CurrentUser.get().companyId(), id, weight, (String) body.get("notes"), qty);
        return Map.of("id", pkg.getId(), "packageNo", pkg.getPackageNo());
    }

    @PostMapping("/{id}/complete-packing")
    public WmsOutboundHeaderDto completePacking(@PathVariable Long id) {
        return toDto(pickingService.completePacking(CurrentUser.get().companyId(), id));
    }

    /** Gövde: {outboundIds: [..]} - aynı depodaki bekleyen sevkiyatları tek toplama dalgasında birleştirir. */
    @PostMapping("/waves")
    public Map<String, Object> createWave(@RequestBody Map<String, Object> body) {
        var principal = CurrentUser.get();
        List<Long> ids = ((List<?>) body.get("outboundIds")).stream().map(o -> Long.valueOf(o.toString())).toList();
        var wave = pickingService.createWave(principal.companyId(), principal.userId(), ids);
        return Map.of("id", wave.getId(), "waveNo", wave.getWaveNo());
    }

    @GetMapping("/waves/{waveId}/tasks")
    public List<com.serp.service.wms.WmsPickingService.WaveTask> waveTasks(@PathVariable Long waveId) {
        return pickingService.waveTasks(CurrentUser.get().companyId(), waveId);
    }

    // ─────────────────────────────── mapping ───────────────────────────────

    private WmsOutboundHeaderDto toDto(WmsOutboundHeader h) {
        WmsOutboundHeaderDto dto = new WmsOutboundHeaderDto();
        dto.setId(h.getId());
        dto.setOutboundNo(h.getOutboundNo());
        dto.setWarehouseId(h.getWarehouseId());
        warehouseRepository.findById(h.getWarehouseId()).ifPresent(w -> dto.setWarehouseName(w.getWarehouseName()));
        dto.setPartyType(h.getPartyType() == null ? null : h.getPartyType().name());
        dto.setPartyId(h.getPartyId());
        dto.setPartyName(partyName(h.getPartyType(), h.getPartyId(), h.getCompanyId()));
        dto.setDriverId(h.getDriverId());
        if (h.getDriverId() != null) {
            driverRepository.findById(h.getDriverId()).ifPresent(d -> dto.setDriverName(d.getDriverFullName()));
        }
        dto.setVehiclePlate(h.getVehiclePlate());
        dto.setStatus(h.getStatus().name());
        dto.setNotes(h.getNotes());
        dto.setCreatedAt(h.getCreatedAt());
        dto.setDispatchedAt(h.getDispatchedAt());
        dto.setWaveId(h.getWaveId());
        dto.setItems(h.getItems().stream().map(this::toItemDto).toList());
        try {
            dto.setRelatedDocuments(documentChainService.relatedSummary(h.getCompanyId(), "WMS_OUTBOUND", h.getId()));
        } catch (RuntimeException ignored) {
        }
        return dto;
    }

    private WmsOutboundItemDto toItemDto(WmsOutboundItem it) {
        WmsOutboundItemDto dto = new WmsOutboundItemDto();
        dto.setId(it.getId());
        dto.setPickedQty(it.getPickedQty());
        dto.setPackedQty(it.getPackedQty());
        dto.setProductId(it.getProductId());
        productRepository.findById(it.getProductId()).ifPresent(p -> {
            dto.setProductName(p.getProductName());
            if (it.getUnit() == null) {
                dto.setUnit(p.getUnit());
            }
        });
        dto.setUnit(it.getUnit() != null ? it.getUnit() : dto.getUnit());
        dto.setExpectedQty(it.getExpectedQty());
        dto.setShippedQty(it.getShippedQty());
        dto.setLotNo(it.getLotNo());
        dto.setSerialNo(it.getSerialNo());
        dto.setExpiryDate(it.getExpiryDate());
        return dto;
    }

    private String partyName(PartyType type, Long id, Long companyId) {
        if (type == null || id == null) {
            return null;
        }
        if (type == PartyType.CUSTOMER) {
            return customerRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                    .map(c -> c.getCompanyName()).orElse(null);
        }
        return supplierRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(s -> s.getCompanyName()).orElse(null);
    }
}
