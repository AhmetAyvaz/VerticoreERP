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

    public WmsOutboundController(
            WmsOutboundService service,
            WarehouseRepository warehouseRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            DriverRepository driverRepository,
            DocumentChainService documentChainService) {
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
