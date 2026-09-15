package com.serp.web.wms;

import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DocumentChainService;
import com.serp.service.wms.WmsInboundService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 141 FAZ 2 - Mal Kabul Listesi (`/wms/inbound`) ve İşleme Sayfası
 * (`/wms/inbound/process/:id`) veri kaynağı. */
@RestController
@RequestMapping("/api/wms/inbound")
public class WmsInboundController {

    private final WmsInboundService service;
    private final WarehouseRepository warehouseRepository;
    private final WarehouseLocationRepository warehouseLocationRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final DocumentChainService documentChainService;

    public WmsInboundController(
            WmsInboundService service,
            WarehouseRepository warehouseRepository,
            WarehouseLocationRepository warehouseLocationRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            DocumentChainService documentChainService) {
        this.service = service;
        this.warehouseRepository = warehouseRepository;
        this.warehouseLocationRepository = warehouseLocationRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.documentChainService = documentChainService;
    }

    @GetMapping
    public List<WmsInboundHeaderDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return service.list(companyId).stream().map(this::toDto).toList();
    }

    @GetMapping("/{id}")
    public WmsInboundHeaderDto get(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(service.get(companyId, id));
    }

    @PostMapping
    public WmsInboundHeaderDto create(@RequestBody WmsInboundHeaderDto request) {
        var principal = CurrentUser.get();
        WmsInboundHeader draft = new WmsInboundHeader();
        draft.setWarehouseId(request.getWarehouseId());
        draft.setPartyType(request.getPartyType() == null || request.getPartyType().isBlank()
                ? null : PartyType.valueOf(request.getPartyType()));
        draft.setPartyId(request.getPartyId());
        draft.setNotes(request.getNotes());
        List<WmsInboundItem> items = request.getItems() == null ? List.of() : request.getItems().stream().map(i -> {
            WmsInboundItem it = new WmsInboundItem();
            it.setProductId(i.getProductId());
            it.setExpectedQty(i.getExpectedQty());
            it.setUnit(i.getUnit());
            it.setLotNo(i.getLotNo());
            it.setSerialNo(i.getSerialNo());
            it.setProductionDate(i.getProductionDate());
            it.setExpiryDate(i.getExpiryDate());
            it.setSupplierBatchRef(i.getSupplierBatchRef());
            return it;
        }).toList();
        WmsInboundHeader saved = service.create(principal.companyId(), principal.userId(), draft, items,
                request.getRelatedDocumentType(), request.getRelatedDocumentId());
        return toDto(saved);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }

    // bkz. PROGRESS madde 168 - canlı bulgu: Map<String, BigDecimal> yalnız sayısal alan taşıyabilirdi;
    // depo görevlisinin kabul miktarıyla BİRLİKTE lot/seri/SKT girebilmesi için Map<String, Object>'e
    // geçildi (tarihler ISO "yyyy-MM-dd" string olarak gelir).
    @PutMapping("/{id}/items/{itemId}")
    public WmsInboundHeaderDto setAcceptedQuantity(@PathVariable Long id, @PathVariable Long itemId, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        BigDecimal acceptedQty = body.get("acceptedQty") == null ? null : new BigDecimal(body.get("acceptedQty").toString());
        String lotNo = (String) body.get("lotNo");
        String serialNo = (String) body.get("serialNo");
        LocalDate productionDate = body.get("productionDate") == null ? null : LocalDate.parse(body.get("productionDate").toString());
        LocalDate expiryDate = body.get("expiryDate") == null ? null : LocalDate.parse(body.get("expiryDate").toString());
        String supplierBatchRef = (String) body.get("supplierBatchRef");
        return toDto(service.setAcceptedQuantity(companyId, id, itemId, acceptedQty, lotNo, serialNo, productionDate,
                expiryDate, supplierBatchRef));
    }

    // bkz. PROGRESS madde 180 - canlı bulgu: "allowOverReceipt" (opsiyonel) - depo görevlisi
    // beklenen miktarı aşan bir okutmayı BİLEREK onaylamak isterse istemci bunu true gönderir
    // (varsayılan false - sert engel uygulanır).
    @PostMapping("/{id}/scan")
    public WmsInboundHeaderDto scan(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        boolean allowOverReceipt = Boolean.TRUE.equals(body.get("allowOverReceipt"));
        return toDto(service.scanBarcode(companyId, id, String.valueOf(body.get("barcode")), allowOverReceipt));
    }

    @PostMapping("/{id}/complete")
    public WmsInboundHeaderDto complete(@PathVariable Long id) {
        return toDto(service.complete(CurrentUser.get().companyId(), id));
    }

    @PostMapping("/{id}/cancel")
    public WmsInboundHeaderDto cancel(@PathVariable Long id) {
        return toDto(service.cancel(CurrentUser.get().companyId(), id));
    }

    // bkz. UI/UX Yeniden Tasarım Paketi madde 10 - `quantity` opsiyonel (boş/null = kalemin TAMAMI,
    // eski davranışla AYNI); doluysa ve kalemin tam miktarından AZ ise KISMİ yerleştirme (kalan
    // miktar için yeni bir "bekliyor" satırı oluşur - bkz. WmsInboundService#putaway).
    @PostMapping("/putaway")
    public ResponseEntity<Void> putaway(@RequestBody Map<String, Object> body) {
        Long itemId = num(body.get("itemId"));
        Long targetLocationId = num(body.get("targetLocationId"));
        BigDecimal quantity = body.get("quantity") == null ? null : new BigDecimal(body.get("quantity").toString());
        service.putaway(CurrentUser.get().companyId(), itemId, targetLocationId, quantity);
        return ResponseEntity.noContent().build();
    }

    /** bkz. madde 10 - barkod okutmalı atama ekranı: ürün barkodu + lokasyon barkodu doğrulanıp çözülür. */
    @PostMapping("/putaway/scan")
    public ResponseEntity<Void> putawayByBarcode(@RequestBody Map<String, Object> body) {
        Long itemId = num(body.get("itemId"));
        BigDecimal quantity = body.get("quantity") == null ? null : new BigDecimal(body.get("quantity").toString());
        service.putawayByBarcode(CurrentUser.get().companyId(), itemId,
                String.valueOf(body.get("productBarcode")), String.valueOf(body.get("locationBarcode")), quantity);
        return ResponseEntity.noContent().build();
    }

    /** bkz. madde 10 - liste→detay akışının ÜST (liste) seviyesi: başlık bazında gruplu özet. */
    @GetMapping("/putaway/headers")
    public List<WmsPutawayHeaderDto> pendingPutawayHeaders() {
        Long companyId = CurrentUser.get().companyId();
        return service.pendingPutawayHeaders(companyId).stream().map(s -> {
            WmsPutawayHeaderDto dto = new WmsPutawayHeaderDto();
            WmsInboundHeader h = s.header();
            dto.setHeaderId(h.getId());
            dto.setInboundNo(h.getInboundNo());
            dto.setWarehouseId(h.getWarehouseId());
            warehouseRepository.findById(h.getWarehouseId()).ifPresent(w -> dto.setWarehouseName(w.getWarehouseName()));
            dto.setPartyName(partyName(h.getPartyType(), h.getPartyId(), h.getCompanyId()));
            dto.setStatus(h.getStatus().name());
            dto.setCompletedAt(h.getCompletedAt());
            dto.setPendingItemCount(s.pendingItemCount());
            dto.setPendingQtyTotal(s.pendingQtyTotal());
            return dto;
        }).toList();
    }

    /** bkz. madde 10 - liste→detay akışının ALT (detay) seviyesi; `headerId` verilirse yalnızca o
     * başlığın bekleyen kalemleri, verilmezse (geriye dönük uyumluluk) TÜM bekleyen kalemler döner. */
    @GetMapping("/putaway/pending")
    public List<WmsInboundItemDto> pendingPutaway(@RequestParam(required = false) Long headerId) {
        Long companyId = CurrentUser.get().companyId();
        List<WmsInboundItem> items = headerId != null
                ? service.pendingPutawayByHeader(companyId, headerId)
                : service.pendingPutaway(companyId);
        return items.stream().map(it -> {
            WmsInboundItemDto dto = toItemDto(it);
            WmsInboundHeader h = it.getHeader();
            dto.setHeaderId(h.getId());
            dto.setInboundNo(h.getInboundNo());
            dto.setPartyName(partyName(h.getPartyType(), h.getPartyId(), h.getCompanyId()));
            Long warehouseId = h.getWarehouseId();
            dto.setWarehouseId(warehouseId);
            warehouseRepository.findById(warehouseId).ifPresent(w -> dto.setWarehouseName(w.getWarehouseName()));
            return dto;
        }).toList();
    }

    private static Long num(Object v) {
        return v == null ? null : Long.valueOf(String.valueOf(v).trim());
    }

    // ─────────────────────────────── mapping ───────────────────────────────

    private WmsInboundHeaderDto toDto(WmsInboundHeader h) {
        WmsInboundHeaderDto dto = new WmsInboundHeaderDto();
        dto.setId(h.getId());
        dto.setInboundNo(h.getInboundNo());
        dto.setWarehouseId(h.getWarehouseId());
        warehouseRepository.findById(h.getWarehouseId()).ifPresent(w -> dto.setWarehouseName(w.getWarehouseName()));
        dto.setPartyType(h.getPartyType() == null ? null : h.getPartyType().name());
        dto.setPartyId(h.getPartyId());
        dto.setPartyName(partyName(h.getPartyType(), h.getPartyId(), h.getCompanyId()));
        dto.setStatus(h.getStatus().name());
        dto.setEntryType(h.getEntryType().name());
        dto.setNotes(h.getNotes());
        dto.setCreatedAt(h.getCreatedAt());
        dto.setCompletedAt(h.getCompletedAt());
        dto.setItems(h.getItems().stream().map(this::toItemDto).toList());
        try {
            dto.setRelatedDocuments(documentChainService.relatedSummary(h.getCompanyId(), "WMS_INBOUND", h.getId()));
        } catch (RuntimeException ignored) {
        }
        return dto;
    }

    private WmsInboundItemDto toItemDto(WmsInboundItem it) {
        WmsInboundItemDto dto = new WmsInboundItemDto();
        dto.setId(it.getId());
        dto.setProductId(it.getProductId());
        productRepository.findById(it.getProductId()).ifPresent(p -> {
            dto.setProductName(p.getProductName());
            if (it.getUnit() == null) {
                dto.setUnit(p.getUnit());
            }
            dto.setTrackingType(p.getTrackingType());
        });
        dto.setUnit(it.getUnit() != null ? it.getUnit() : dto.getUnit());
        dto.setExpectedQty(it.getExpectedQty());
        dto.setAcceptedQty(it.getAcceptedQty());
        dto.setTargetLocationId(it.getTargetLocationId());
        if (it.getTargetLocationId() != null) {
            warehouseLocationRepository.findById(it.getTargetLocationId())
                    .map(WarehouseLocation::getCode).ifPresent(dto::setTargetLocationCode);
        }
        dto.setLotNo(it.getLotNo());
        dto.setSerialNo(it.getSerialNo());
        dto.setProductionDate(it.getProductionDate());
        dto.setExpiryDate(it.getExpiryDate());
        dto.setSupplierBatchRef(it.getSupplierBatchRef());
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
