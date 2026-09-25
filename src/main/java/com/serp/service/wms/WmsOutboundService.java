package com.serp.service.wms;

import com.serp.domain.inventory.Product;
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
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.repository.WmsOutboundHeaderRepository;
import com.serp.repository.WmsOutboundItemRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.OrderFulfillmentService;
import com.serp.service.OrderReferenceValidator;
import com.serp.service.StockLotService;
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
    private final ProductRepository productRepository;
    private final StockLotService stockLotService;
    private final OrderReferenceValidator orderReferenceValidator;
    private final OrderFulfillmentService orderFulfillmentService;
    private final WmsPickingService pickingService;

    public WmsOutboundService(
            WmsOutboundHeaderRepository headerRepository,
            WmsOutboundItemRepository itemRepository,
            WmsDocumentRelationRepository documentRelationRepository,
            WarehouseRepository warehouseRepository,
            WarehouseLocationRepository warehouseLocationRepository,
            WarehouseLocationService warehouseLocationService,
            StockMovementService stockMovementService,
            DriverRepository driverRepository,
            DocumentNumberGenerator documentNumberGenerator,
            ProductRepository productRepository,
            StockLotService stockLotService,
            OrderReferenceValidator orderReferenceValidator,
            OrderFulfillmentService orderFulfillmentService,
            WmsPickingService pickingService) {
        this.pickingService = pickingService;
        this.headerRepository = headerRepository;
        this.itemRepository = itemRepository;
        this.documentRelationRepository = documentRelationRepository;
        this.warehouseRepository = warehouseRepository;
        this.warehouseLocationRepository = warehouseLocationRepository;
        this.warehouseLocationService = warehouseLocationService;
        this.stockMovementService = stockMovementService;
        this.driverRepository = driverRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.productRepository = productRepository;
        this.stockLotService = stockLotService;
        this.orderReferenceValidator = orderReferenceValidator;
        this.orderFulfillmentService = orderFulfillmentService;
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
        orderReferenceValidator.requireProducts(companyId,
                items.stream().map(WmsOutboundItem::getProductId).toList());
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
        boolean picked = h.getStatus() == WmsOutboundStatus.PICKED || h.getStatus() == WmsOutboundStatus.PACKED;
        if (!picked) {
            requirePending(h);
            if (pickingService.pickRequired(companyId, h.getWarehouseId())) {
                throw new BusinessRuleViolationException("Bu depoda sevkten önce toplama gerekir: önce 'Toplamayı Başlat' ile toplama listesini tamamlayın.");
            }
        } else if (h.getStatus() == WmsOutboundStatus.PICKED && pickingService.packRequired(companyId, h.getWarehouseId())) {
            throw new BusinessRuleViolationException("Bu depoda sevkten önce paketleme (koli) gerekir.");
        }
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
            it.setShippedQty(picked ? it.getPickedQty() : it.getExpectedQty());
            if (it.getShippedQty().signum() <= 0) {
                itemRepository.save(it); // toplanamayan kalem sevk edilmez
                continue;
            }
            stockMovementService.recordOut(companyId, it.getProductId(), h.getWarehouseId(),
                    StockMovementType.WMS_SEVKIYAT, h.getId(), it.getShippedQty(), BigDecimal.ZERO);
            // bkz. PROGRESS madde 168 - canlı bulgu: lot/seri/SKT takipli ürünlerde bu çağrı eskiden
            // hiç yapılmıyordu (staging'e ertelenen sevkiyatlarda lot düşümü tamamen kayboluyordu) -
            // İrsaliye/Fatura kalemleriyle AYNI "FEFO + ilk tüketilen lotu kaleme yaz" deseni.
            Product product = productRepository.findById(it.getProductId()).orElse(null);
            var lotLines = picked ? pickingService.pickLines(companyId, h.getId()).stream()
                    .filter(pl -> pl.getOutboundItemId().equals(it.getId()) && pl.getLotNo() != null && pl.getPickedQty().signum() > 0).toList()
                    : java.util.List.<com.serp.domain.wms.WmsPickLine>of();
            if (stockLotService.isTracked(product) && !lotLines.isEmpty()) {
                // raf lot kırılımından toplanan lot(lar) bazında düş; kalemde ilk lot kaydedilir
                for (var pl : lotLines) {
                    stockLotService.issue(companyId, product, h.getWarehouseId(), pl.getPickedQty(), pl.getLotNo(), null);
                    if (stagingLocationId != null) {
                        warehouseLocationService.adjustLotBalance(companyId, stagingLocationId, it.getProductId(), pl.getLotNo(), pl.getExpiryDate(), pl.getPickedQty().negate());
                    }
                }
                it.setLotNo(lotLines.get(0).getLotNo());
                it.setExpiryDate(lotLines.get(0).getExpiryDate());
            } else if (stockLotService.isTracked(product)) {
                var consumed = stockLotService.issue(companyId, product, h.getWarehouseId(), it.getShippedQty(),
                        it.getLotNo(), it.getSerialNo());
                if (!consumed.isEmpty()) {
                    it.setLotNo(consumed.get(0).lotNo());
                    it.setSerialNo(consumed.get(0).serialNo());
                    it.setExpiryDate(consumed.get(0).expiryDate());
                }
            }
            itemRepository.save(it);
            if (stagingLocationId != null) {
                warehouseLocationService.adjustBalance(companyId, stagingLocationId, it.getProductId(), it.getShippedQty().negate());
            } else if (picked) {
                // sevkiyat zemini yok: toplanan mal doğrudan kaynak raflardan düşer
                for (var line : pickingService.pickLines(companyId, h.getId())) {
                    if (line.getOutboundItemId().equals(it.getId()) && line.getLocationId() != null && line.getPickedQty().signum() > 0) {
                        warehouseLocationService.adjustBalance(companyId, line.getLocationId(), it.getProductId(), line.getPickedQty().negate());
                    }
                }
            }
        }
        h.setStatus(WmsOutboundStatus.DISPATCHED);
        h.setDispatchedAt(LocalDateTime.now());
        WmsOutboundHeader saved = headerRepository.save(h);
        // bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): bağlı bir Satış
        // Siparişi varsa, rezervasyon/dispatched_quantity artık İrsaliye onayında DEĞİL, TAM
        // BURADA (GERÇEK fiziksel sevkiyat anında) çözülür - DeliveryNoteService#approve staging
        // açık depolarda bu köprüyü artık çağırmıyor (bkz. isStockDeferredToWms gate'i).
        orderFulfillmentService.onWmsOutboundDispatched(saved);
        return saved;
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
                // bkz. PROGRESS madde 192 - canlı bulgu: dispatch()'in issue()'ıyla SİMETRİK
                // receive() burada hiç çağrılmıyordu - Sevkiyat iptalinde current_stock doğru geri
                // artsa da stock_lots kalıcı olarak eksik kalıyordu (bu üründe sonraki FEFO çıkışı
                // artık başarısız olabilir ya da yanlış partiden düşebilirdi).
                Product product = productRepository.findById(it.getProductId()).orElse(null);
                var lotLines = pickingService.pickLines(companyId, h.getId()).stream()
                        .filter(pl -> pl.getOutboundItemId().equals(it.getId()) && pl.getLotNo() != null && pl.getPickedQty().signum() > 0).toList();
                if (stockLotService.isTracked(product) && !lotLines.isEmpty()) {
                    for (var pl : lotLines) {
                        stockLotService.receive(companyId, product, h.getWarehouseId(), pl.getPickedQty(), pl.getLotNo(), null, null, pl.getExpiryDate(), null);
                        if (stagingLocationId != null) {
                            warehouseLocationService.adjustLotBalance(companyId, stagingLocationId, it.getProductId(), pl.getLotNo(), pl.getExpiryDate(), pl.getPickedQty());
                        }
                    }
                } else if (stockLotService.isTracked(product)) {
                    stockLotService.receive(companyId, product, h.getWarehouseId(), it.getShippedQty(),
                            it.getLotNo(), it.getSerialNo(), null, it.getExpiryDate(), null);
                }
                if (stagingLocationId != null) {
                    warehouseLocationService.adjustBalance(companyId, stagingLocationId, it.getProductId(), it.getShippedQty());
                }
            }
            // bkz. PROGRESS madde 196 - dispatch()'in onWmsOutboundDispatched()'ıyla SİMETRİK
            // geri alma: bağlı Satış Siparişi varsa rezervasyon geri kurulur.
            orderFulfillmentService.onWmsOutboundCancelled(h);
        }
        if (h.getStatus() == WmsOutboundStatus.PICKING || h.getStatus() == WmsOutboundStatus.PICKED
                || h.getStatus() == WmsOutboundStatus.PACKED) {
            pickingService.releasePicked(companyId, h); // toplanan mal sevkiyat zemininden raflara döner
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
