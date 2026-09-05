package com.serp.service.wms;

import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.logistics.Driver;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.wms.WmsDocumentRelation;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.domain.wms.WmsOutboundStatus;
import com.serp.repository.DriverRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.repository.WmsOutboundHeaderRepository;
import com.serp.repository.WmsOutboundItemRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.StockMovementService;
import com.serp.service.WarehouseLocationService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 141 FAZ 3 - WMS Sevkiyat (Outbound). {@link WmsInboundService} sınıf
 * yorumundaki AYNI ilkeyle basitleştirilmiş yaşam döngüsü: {@code PENDING} (=TASLAK, stok etkisi
 * yok) → {@code dispatch()} (=ONAY: Şoför/Plaka seçimiyle TEK SEFERDE stok düşer) →
 * {@code DISPATCHED} → {@code cancel()} ters kayıtla geri alır. Şoför/Araç için AYRI bir tablo
 * İCAT EDİLMEDİ - mevcut {@link Driver} (drivers, {@code /inventory/drivers}) FK ile kullanılır.
 */
@Service
public class WmsOutboundService {

    private static final String STAGING_CODE = "STAGING-OUT";

    private final WmsOutboundHeaderRepository headerRepository;
    private final WmsOutboundItemRepository itemRepository;
    private final WmsDocumentRelationRepository documentRelationRepository;
    private final WarehouseRepository warehouseRepository;
    private final WarehouseLocationRepository warehouseLocationRepository;
    private final WarehouseLocationService warehouseLocationService;
    private final StockMovementService stockMovementService;
    private final DriverRepository driverRepository;
    private final DocumentNumberGenerator documentNumberGenerator;

    public WmsOutboundService(
            WmsOutboundHeaderRepository headerRepository,
            WmsOutboundItemRepository itemRepository,
            WmsDocumentRelationRepository documentRelationRepository,
            WarehouseRepository warehouseRepository,
            WarehouseLocationRepository warehouseLocationRepository,
            WarehouseLocationService warehouseLocationService,
            StockMovementService stockMovementService,
            DriverRepository driverRepository,
            DocumentNumberGenerator documentNumberGenerator) {
        this.headerRepository = headerRepository;
        this.itemRepository = itemRepository;
        this.documentRelationRepository = documentRelationRepository;
        this.warehouseRepository = warehouseRepository;
        this.warehouseLocationRepository = warehouseLocationRepository;
        this.warehouseLocationService = warehouseLocationService;
        this.stockMovementService = stockMovementService;
        this.driverRepository = driverRepository;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    // ─────────────────────────────── sorgular ───────────────────────────────

    public List<WmsOutboundHeader> list(Long companyId) {
        return headerRepository.findByCompanyIdOrderByIdDesc(companyId);
    }

    public WmsOutboundHeader get(Long companyId, Long id) {
        return headerRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Sevkiyat fişi bulunamadı: id=" + id));
    }

    public List<WmsDocumentRelation> relations(Long outboundId) {
        return documentRelationRepository.findByOutboundId(outboundId);
    }

    // ─────────────────────────────── PENDING CRUD ───────────────────────────────

    @Transactional
    public WmsOutboundHeader create(Long companyId, Long userId, WmsOutboundHeader draft, List<WmsOutboundItem> items,
            String relatedDocumentType, Long relatedDocumentId) {
        warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(draft.getWarehouseId(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Depo bulunamadı: id=" + draft.getWarehouseId()));
        if (items == null || items.isEmpty()) {
            throw new BusinessRuleViolationException("Fişte en az bir kalem olmalıdır.");
        }
        draft.setId(null);
        draft.setCompanyId(companyId);
        draft.setCreatedBy(userId);
        draft.setStatus(WmsOutboundStatus.PENDING);
        draft.setDriverId(null);
        draft.setVehiclePlate(null);
        draft.setDispatchedAt(null);
        draft.setCreatedAt(LocalDateTime.now());
        draft.setOutboundNo(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.WMS_OUTBOUND, "WMS_OUTBOUND_NUMBERING_FORMAT", "SVK", "WMS_OUTBOUND"));
        draft.getItems().clear();
        WmsOutboundHeader saved = headerRepository.save(draft);
        for (WmsOutboundItem it : items) {
            if (it.getProductId() == null || it.getExpectedQty() == null || it.getExpectedQty().signum() <= 0) {
                throw new BusinessRuleViolationException("Her kalemde ürün ve sıfırdan büyük miktar zorunludur.");
            }
            it.setId(null);
            it.setHeader(saved);
            if (it.getShippedQty() == null) {
                it.setShippedQty(BigDecimal.ZERO);
            }
            itemRepository.save(it);
            saved.getItems().add(it);
        }
        if (relatedDocumentType != null && !relatedDocumentType.isBlank() && relatedDocumentId != null) {
            WmsDocumentRelation rel = new WmsDocumentRelation();
            rel.setOutboundId(saved.getId());
            rel.setRelatedDocumentType(relatedDocumentType);
            rel.setRelatedDocumentId(relatedDocumentId);
            documentRelationRepository.save(rel);
        }
        return get(companyId, saved.getId());
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        WmsOutboundHeader h = get(companyId, id);
        requirePending(h);
        headerRepository.delete(h);
    }

    // ─────────────────────────────── SEVK ET (dispatch) ───────────────────────────────

    @Transactional
    public WmsOutboundHeader dispatch(Long companyId, Long id, Long driverId, String vehiclePlate) {
        WmsOutboundHeader h = get(companyId, id);
        requirePending(h);
        if (driverId != null) {
            Driver driver = driverRepository.findById(driverId)
                    .orElseThrow(() -> new BusinessRuleViolationException("Şoför bulunamadı: id=" + driverId));
            h.setDriverId(driver.getId());
            h.setVehiclePlate(vehiclePlate != null && !vehiclePlate.isBlank() ? vehiclePlate : driver.getDefaultPlate());
        } else {
            h.setVehiclePlate(vehiclePlate);
        }

        Warehouse warehouse = warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(h.getWarehouseId(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Depo bulunamadı: id=" + h.getWarehouseId()));
        Long stagingLocationId = Boolean.TRUE.equals(warehouse.getIsLocationRequired())
                ? warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(companyId, warehouse.getId(), STAGING_CODE)
                        .map(WarehouseLocation::getId).orElse(null)
                : null;

        for (WmsOutboundItem it : h.getItems()) {
            it.setShippedQty(it.getExpectedQty());
            itemRepository.save(it);
            stockMovementService.recordOut(companyId, it.getProductId(), h.getWarehouseId(),
                    StockMovementType.WMS_SEVKIYAT, h.getId(), it.getShippedQty(), BigDecimal.ZERO);
            if (stagingLocationId != null) {
                warehouseLocationService.adjustBalance(companyId, stagingLocationId, it.getProductId(), it.getShippedQty().negate());
            }
        }
        h.setStatus(WmsOutboundStatus.DISPATCHED);
        h.setDispatchedAt(LocalDateTime.now());
        return headerRepository.save(h);
    }

    @Transactional
    public WmsOutboundHeader cancel(Long companyId, Long id) {
        WmsOutboundHeader h = get(companyId, id);
        if (h.getStatus() == WmsOutboundStatus.CANCELLED) {
            throw new BusinessRuleViolationException("Fiş zaten iptal edilmiş.");
        }
        if (h.getStatus() == WmsOutboundStatus.DISPATCHED) {
            Warehouse warehouse = warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(h.getWarehouseId(), companyId)
                    .orElse(null);
            Long stagingLocationId = warehouse != null && Boolean.TRUE.equals(warehouse.getIsLocationRequired())
                    ? warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(companyId, warehouse.getId(), STAGING_CODE)
                            .map(WarehouseLocation::getId).orElse(null)
                    : null;
            for (WmsOutboundItem it : h.getItems()) {
                if (it.getShippedQty() == null || it.getShippedQty().signum() <= 0) {
                    continue;
                }
                stockMovementService.recordIn(companyId, it.getProductId(), h.getWarehouseId(),
                        StockMovementType.WMS_IPTAL, h.getId(), it.getShippedQty(), BigDecimal.ZERO);
                if (stagingLocationId != null) {
                    warehouseLocationService.adjustBalance(companyId, stagingLocationId, it.getProductId(), it.getShippedQty());
                }
            }
        }
        h.setStatus(WmsOutboundStatus.CANCELLED);
        return headerRepository.save(h);
    }

    private static void requirePending(WmsOutboundHeader h) {
        if (h.getStatus() != WmsOutboundStatus.PENDING) {
            throw new BusinessRuleViolationException("Bu işlem yalnızca BEKLEMEDE durumundaki fişte yapılabilir.");
        }
    }
}
