package com.serp.service.wms;

import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.parameter.ScopeContext;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.domain.wms.WmsOutboundStatus;
import com.serp.domain.wms.WmsPackage;
import com.serp.domain.wms.WmsPackageItem;
import com.serp.domain.wms.WmsPickLine;
import com.serp.domain.wms.WmsWave;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsOutboundHeaderRepository;
import com.serp.repository.WmsOutboundItemRepository;
import com.serp.repository.WmsPackageRepository;
import com.serp.repository.WmsPickLineRepository;
import com.serp.repository.WmsWaveRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ParameterResolver;
import com.serp.service.WarehouseLocationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WMS çıkış akışı: Sevkiyat (PENDING) → Toplama (PICKING → PICKED) → Paketleme (PACKED) → Sevk (DISPATCHED, bkz.
 * {@link WmsOutboundService#dispatch}). Toplama, mal raflardan sevkiyat zeminine (STAGING-OUT) taşır; genel stok sevkte düşer.
 * Politikalar parametriktir (depo bazında ezilebilir): WMS_PICK_REQUIRED, WMS_PICK_STRATEGY, WMS_SHORT_PICK_POLICY,
 * WMS_PACK_REQUIRED. Toplama kapalıyken (varsayılan) eski doğrudan sevk davranışı aynen sürer.
 */
@Service
public class WmsPickingService {

    static final String STAGING_CODE = "STAGING-OUT";

    private final WmsOutboundHeaderRepository headerRepository;
    private final WmsPickLineRepository pickLineRepository;
    private final WmsOutboundItemRepository itemRepository;
    private final WmsPackageRepository packageRepository;
    private final WmsWaveRepository waveRepository;
    private final StockByLocationRepository stockRepository;
    private final WarehouseLocationRepository locationRepository;
    private final WarehouseRepository warehouseRepository;
    private final WarehouseLocationService warehouseLocationService;
    private final ParameterResolver parameterResolver;
    private final com.serp.repository.StockByLocationLotRepository lotRepository;
    private final com.serp.repository.ProductRepository productRepository;
    private final com.serp.service.StockLotService stockLotService;

    public WmsPickingService(WmsOutboundHeaderRepository headerRepository, WmsPickLineRepository pickLineRepository,
            WmsOutboundItemRepository itemRepository,
            WmsPackageRepository packageRepository, WmsWaveRepository waveRepository,
            StockByLocationRepository stockRepository, WarehouseLocationRepository locationRepository,
            WarehouseRepository warehouseRepository, WarehouseLocationService warehouseLocationService,
            ParameterResolver parameterResolver, com.serp.repository.StockByLocationLotRepository lotRepository,
            com.serp.repository.ProductRepository productRepository, com.serp.service.StockLotService stockLotService) {
        this.lotRepository = lotRepository;
        this.productRepository = productRepository;
        this.stockLotService = stockLotService;
        this.headerRepository = headerRepository;
        this.pickLineRepository = pickLineRepository;
        this.itemRepository = itemRepository;
        this.packageRepository = packageRepository;
        this.waveRepository = waveRepository;
        this.stockRepository = stockRepository;
        this.locationRepository = locationRepository;
        this.warehouseRepository = warehouseRepository;
        this.warehouseLocationService = warehouseLocationService;
        this.parameterResolver = parameterResolver;
    }

    // ─────────────────────────────── politikalar ───────────────────────────────

    private String policy(Long companyId, Long warehouseId, String key, String def) {
        return parameterResolver.resolveString(companyId, key, ScopeContext.warehouse(warehouseId), LocalDate.now(), def);
    }

    public boolean pickRequired(Long companyId, Long warehouseId) {
        return "true".equalsIgnoreCase(policy(companyId, warehouseId, "WMS_PICK_REQUIRED", "false"));
    }

    public boolean packRequired(Long companyId, Long warehouseId) {
        return "true".equalsIgnoreCase(policy(companyId, warehouseId, "WMS_PACK_REQUIRED", "false"));
    }

    // ─────────────────────────────── yardımcılar ───────────────────────────────

    private WmsOutboundHeader load(Long companyId, Long id) {
        return headerRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Sevkiyat fişi bulunamadı: id=" + id));
    }

    private boolean locationTracked(Long companyId, Long warehouseId) {
        return warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(warehouseId, companyId)
                .map(Warehouse::getIsLocationRequired).map(Boolean.TRUE::equals).orElse(false);
    }

    private Long stagingLocationId(Long companyId, Long warehouseId) {
        return locationTracked(companyId, warehouseId)
                ? locationRepository.findByCompanyIdAndWarehouseIdAndCode(companyId, warehouseId, STAGING_CODE)
                        .map(WarehouseLocation::getId).orElse(null)
                : null;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public List<WmsPickLine> pickLines(Long companyId, Long outboundId) {
        WmsOutboundHeader h = load(companyId, outboundId);
        List<Long> itemIds = h.getItems().stream().map(WmsOutboundItem::getId).toList();
        return itemIds.isEmpty() ? List.of() : pickLineRepository.findByOutboundItemIdIn(itemIds);
    }

    public List<WmsPackage> packages(Long companyId, Long outboundId) {
        load(companyId, outboundId);
        return packageRepository.findByOutboundIdOrderByIdAsc(outboundId);
    }

    // ─────────────────────────────── toplama ───────────────────────────────

    /** Toplama listesini açar: her kalem için stratejiye göre raflardan miktar ayırır (eksik kalırsa satır eksik kalır). */
    @Transactional
    public WmsOutboundHeader startPicking(Long companyId, Long outboundId) {
        WmsOutboundHeader h = load(companyId, outboundId);
        if (h.getStatus() != WmsOutboundStatus.PENDING) {
            throw new BusinessRuleViolationException("Toplama yalnızca BEKLEMEDE durumundaki sevkiyat için başlatılır.");
        }
        boolean tracked = locationTracked(companyId, h.getWarehouseId());
        String strategy = policy(companyId, h.getWarehouseId(), "WMS_PICK_STRATEGY", "FEFO");
        Comparator<StockByLocation> order = Comparator.comparing(StockByLocation::getUpdatedAt);
        if ("LIFO".equalsIgnoreCase(strategy)) {
            order = order.reversed();
        }
        for (WmsOutboundItem it : h.getItems()) {
            if (!tracked) {
                addLine(companyId, it, null, it.getExpectedQty());
                continue;
            }
            if (isLotTracked(it.getProductId())) {
                allocateLotTracked(companyId, h, it, order);
                continue;
            }
            BigDecimal remaining = it.getExpectedQty();
            List<StockByLocation> candidates = stockRepository.findByCompanyIdAndProductId(companyId, it.getProductId()).stream()
                    .filter(s -> s.getQuantity().signum() > 0 && pickable(companyId, h.getWarehouseId(), s.getLocationId()))
                    .sorted(order).toList();
            for (StockByLocation s : candidates) {
                if (remaining.signum() <= 0) {
                    break;
                }
                BigDecimal free = s.getQuantity().subtract(nz(pickLineRepository.openAllocated(s.getLocationId(), it.getProductId())));
                BigDecimal take = free.min(remaining);
                if (take.signum() > 0) {
                    addLine(companyId, it, s.getLocationId(), take);
                    remaining = remaining.subtract(take);
                }
            }
        }
        h.setStatus(WmsOutboundStatus.PICKING);
        return headerRepository.save(h);
    }

    /** LOT / LOT+SKT takipli ürün (seri no takipli değil). */
    private boolean isLotTracked(Long productId) {
        return productRepository.findById(productId)
                .filter(p -> stockLotService.isTracked(p) && !"SERIAL".equals(p.getTrackingType())).isPresent();
    }

    /** Lot takipli ürünü raflardaki lot kırılımından SKT'si en yakın lottan başlayarak ayırır (süresi geçmiş lot atlanır);
     * lot kırılımı olmayan kalan miktar (lotsuz genel stok) seçili raf sırasıyla tamamlanır. */
    private void allocateLotTracked(Long companyId, WmsOutboundHeader h, WmsOutboundItem it, Comparator<StockByLocation> order) {
        Long productId = it.getProductId();
        java.util.Map<Long, BigDecimal> locFree = new java.util.HashMap<>();
        List<StockByLocation> balances = stockRepository.findByCompanyIdAndProductId(companyId, productId).stream()
                .filter(sb -> sb.getQuantity().signum() > 0 && pickable(companyId, h.getWarehouseId(), sb.getLocationId())).sorted(order).toList();
        for (StockByLocation sb : balances) {
            locFree.put(sb.getLocationId(), sb.getQuantity().subtract(nz(pickLineRepository.openAllocated(sb.getLocationId(), productId))));
        }
        LocalDate today = LocalDate.now();
        List<com.serp.domain.inventory.StockByLocationLot> lots = lotRepository.findByCompanyIdAndProductId(companyId, productId).stream()
                .filter(l -> locFree.containsKey(l.getLocationId()) && l.getQuantity().signum() > 0
                        && (l.getExpiryDate() == null || !l.getExpiryDate().isBefore(today)))
                .sorted(Comparator.comparing(com.serp.domain.inventory.StockByLocationLot::getExpiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(com.serp.domain.inventory.StockByLocationLot::getId))
                .toList();
        BigDecimal remaining = it.getExpectedQty();
        for (var lot : lots) {
            if (remaining.signum() <= 0) {
                break;
            }
            BigDecimal lotAllocated = pickLineRepository.findOpenByLocationAndProduct(lot.getLocationId(), productId).stream()
                    .filter(l -> lot.getLotNo().equals(l.getLotNo())).map(l -> l.getQty().subtract(l.getPickedQty()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal take = lot.getQuantity().subtract(lotAllocated).min(locFree.get(lot.getLocationId())).min(remaining);
            if (take.signum() > 0) {
                addLine(companyId, it, lot.getLocationId(), take, lot.getLotNo(), lot.getExpiryDate());
                locFree.merge(lot.getLocationId(), take.negate(), BigDecimal::add);
                remaining = remaining.subtract(take);
            }
        }
        for (StockByLocation sb : balances) {
            if (remaining.signum() <= 0) {
                break;
            }
            BigDecimal take = locFree.get(sb.getLocationId()).min(remaining);
            if (take.signum() > 0) {
                addLine(companyId, it, sb.getLocationId(), take, null, null);
                locFree.merge(sb.getLocationId(), take.negate(), BigDecimal::add);
                remaining = remaining.subtract(take);
            }
        }
    }

    private boolean pickable(Long companyId, Long warehouseId, Long locationId) {
        return locationRepository.findById(locationId)
                .filter(l -> companyId.equals(l.getCompanyId()) && warehouseId.equals(l.getWarehouseId()))
                .map(l -> Boolean.TRUE.equals(l.getIsPickable()) && Boolean.TRUE.equals(l.getIsActive())).orElse(false);
    }

    private void addLine(Long companyId, WmsOutboundItem it, Long locationId, BigDecimal qty) {
        addLine(companyId, it, locationId, qty, null, null);
    }

    private void addLine(Long companyId, WmsOutboundItem it, Long locationId, BigDecimal qty, String lotNo, LocalDate expiry) {
        WmsPickLine line = new WmsPickLine();
        line.setLotNo(lotNo);
        line.setExpiryDate(expiry);
        line.setCompanyId(companyId);
        line.setOutboundItemId(it.getId());
        line.setLocationId(locationId);
        line.setQty(qty);
        pickLineRepository.save(line);
    }

    /** Bir satırın fiilen toplanan miktarını girer (0..satır miktarı); raftan sevkiyat zeminine taşır. */
    @Transactional
    public WmsPickLine confirmPick(Long companyId, Long lineId, BigDecimal pickedQty) {
        WmsPickLine line = pickLineRepository.findById(lineId)
                .filter(l -> companyId.equals(l.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Toplama satırı bulunamadı: id=" + lineId));
        WmsOutboundItem item = itemOf(companyId, line);
        WmsOutboundHeader h = item.getHeader();
        if (h.getStatus() != WmsOutboundStatus.PICKING) {
            throw new BusinessRuleViolationException("Toplama yalnızca TOPLANIYOR durumundaki sevkiyatta girilir.");
        }
        if (pickedQty == null || pickedQty.signum() < 0 || pickedQty.compareTo(line.getQty()) > 0) {
            throw new BusinessRuleViolationException("Toplanan miktar 0 ile satır miktarı (" + line.getQty() + ") arasında olmalıdır.");
        }
        BigDecimal delta = pickedQty.subtract(line.getPickedQty());
        Long staging = stagingLocationId(companyId, h.getWarehouseId());
        if (staging != null && line.getLocationId() != null && delta.signum() != 0) {
            warehouseLocationService.adjustBalance(companyId, line.getLocationId(), item.getProductId(), delta.negate());
            warehouseLocationService.adjustBalance(companyId, staging, item.getProductId(), delta);
            warehouseLocationService.adjustLotBalance(companyId, line.getLocationId(), item.getProductId(), line.getLotNo(), line.getExpiryDate(), delta.negate());
            warehouseLocationService.adjustLotBalance(companyId, staging, item.getProductId(), line.getLotNo(), line.getExpiryDate(), delta);
        }
        line.setPickedQty(pickedQty);
        pickLineRepository.save(line);
        item.setPickedQty(pickLineRepository.findByOutboundItemIdIn(List.of(item.getId())).stream()
                .map(WmsPickLine::getPickedQty).reduce(BigDecimal.ZERO, BigDecimal::add));
        headerRepository.save(h);
        return line;
    }

    private WmsOutboundItem itemOf(Long companyId, WmsPickLine line) {
        return itemRepository.findById(line.getOutboundItemId())
                .filter(i -> companyId.equals(i.getHeader().getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Toplama satırının kalemi bulunamadı."));
    }

    /** Toplamayı bitirir. Eksik toplanan kalem varsa WMS_SHORT_PICK_POLICY: BLOCK = tamamlanamaz, ALLOW_PARTIAL = toplanan kadarı sevk edilir. */
    @Transactional
    public WmsOutboundHeader completePicking(Long companyId, Long outboundId) {
        WmsOutboundHeader h = load(companyId, outboundId);
        if (h.getStatus() != WmsOutboundStatus.PICKING) {
            throw new BusinessRuleViolationException("Yalnızca TOPLANIYOR durumundaki sevkiyat tamamlanabilir.");
        }
        boolean anyPicked = h.getItems().stream().anyMatch(i -> nz(i.getPickedQty()).signum() > 0);
        if (!anyPicked) {
            throw new BusinessRuleViolationException("Hiçbir kalem toplanmadı; en az bir satırın toplanan miktarını girin.");
        }
        boolean short_ = h.getItems().stream().anyMatch(i -> nz(i.getPickedQty()).compareTo(i.getExpectedQty()) < 0);
        if (short_ && !"ALLOW_PARTIAL".equalsIgnoreCase(policy(companyId, h.getWarehouseId(), "WMS_SHORT_PICK_POLICY", "BLOCK"))) {
            throw new BusinessRuleViolationException(
                    "Eksik toplanan kalem var. Eksikle tamamlamak için Eksik Toplama Politikası 'Toplanan kadarı sevk et' olmalı.");
        }
        h.setStatus(WmsOutboundStatus.PICKED);
        return headerRepository.save(h);
    }

    // ─────────────────────────────── paketleme ───────────────────────────────

    /** Bir koli oluşturur: {@code qtyByItemId} kalem → koliye konan miktar (toplanan miktarı aşamaz). */
    @Transactional
    public WmsPackage addPackage(Long companyId, Long outboundId, BigDecimal weightKg, String notes, Map<Long, BigDecimal> qtyByItemId) {
        WmsOutboundHeader h = load(companyId, outboundId);
        if (h.getStatus() != WmsOutboundStatus.PICKED && h.getStatus() != WmsOutboundStatus.PACKED) {
            throw new BusinessRuleViolationException("Paketleme yalnızca toplaması tamamlanmış sevkiyatta yapılır.");
        }
        if (qtyByItemId == null || qtyByItemId.isEmpty()) {
            throw new BusinessRuleViolationException("Koliye en az bir kalem koyun.");
        }
        Map<Long, WmsOutboundItem> items = new LinkedHashMap<>();
        h.getItems().forEach(i -> items.put(i.getId(), i));
        WmsPackage pkg = new WmsPackage();
        pkg.setCompanyId(companyId);
        pkg.setOutboundId(outboundId);
        pkg.setWeightKg(weightKg);
        pkg.setNotes(notes);
        pkg.setPackageNo(h.getOutboundNo() + "-K" + (packageRepository.findByOutboundIdOrderByIdAsc(outboundId).size() + 1));
        for (Map.Entry<Long, BigDecimal> e : qtyByItemId.entrySet()) {
            WmsOutboundItem it = items.get(e.getKey());
            BigDecimal qty = e.getValue();
            if (it == null || qty == null || qty.signum() <= 0) {
                throw new BusinessRuleViolationException("Geçersiz koli kalemi/miktarı.");
            }
            if (nz(it.getPackedQty()).add(qty).compareTo(nz(it.getPickedQty())) > 0) {
                throw new BusinessRuleViolationException("Koliye konan toplam miktar toplanan miktarı (" + it.getPickedQty() + ") aşamaz.");
            }
            it.setPackedQty(nz(it.getPackedQty()).add(qty));
            WmsPackageItem pi = new WmsPackageItem();
            pi.setOutboundItemId(it.getId());
            pi.setQty(qty);
            pkg.getItems().add(pi);
        }
        headerRepository.save(h);
        return packageRepository.save(pkg);
    }

    /** Paketlemeyi bitirir: toplanan tüm miktar kolilenmiş olmalıdır. */
    @Transactional
    public WmsOutboundHeader completePacking(Long companyId, Long outboundId) {
        WmsOutboundHeader h = load(companyId, outboundId);
        if (h.getStatus() != WmsOutboundStatus.PICKED) {
            throw new BusinessRuleViolationException("Yalnızca toplaması tamamlanmış sevkiyatın paketlemesi bitirilebilir.");
        }
        boolean unpacked = h.getItems().stream().anyMatch(i -> nz(i.getPackedQty()).compareTo(nz(i.getPickedQty())) < 0);
        if (unpacked) {
            throw new BusinessRuleViolationException("Toplanan mallardan koliye konmayan miktar var.");
        }
        h.setStatus(WmsOutboundStatus.PACKED);
        return headerRepository.save(h);
    }

    // ─────────────────────────────── iptal ───────────────────────────────

    /** İptalde toplanıp sevkiyat zeminine taşınmış mal kaynak raflara geri döner (sevkten önceki durumlar için). */
    @Transactional
    public void releasePicked(Long companyId, WmsOutboundHeader h) {
        Long staging = stagingLocationId(companyId, h.getWarehouseId());
        if (staging == null) {
            return;
        }
        for (WmsPickLine line : pickLines(companyId, h.getId())) {
            if (line.getLocationId() != null && line.getPickedQty().signum() > 0) {
                Long productId = h.getItems().stream().filter(i -> i.getId().equals(line.getOutboundItemId()))
                        .map(WmsOutboundItem::getProductId).findFirst().orElseThrow();
                warehouseLocationService.adjustBalance(companyId, staging, productId, line.getPickedQty().negate());
                warehouseLocationService.adjustBalance(companyId, line.getLocationId(), productId, line.getPickedQty());
                warehouseLocationService.adjustLotBalance(companyId, staging, productId, line.getLotNo(), line.getExpiryDate(), line.getPickedQty().negate());
                warehouseLocationService.adjustLotBalance(companyId, line.getLocationId(), productId, line.getLotNo(), line.getExpiryDate(), line.getPickedQty());
            }
        }
    }

    // ─────────────────────────────── dalga ───────────────────────────────

    public record WaveTask(Long locationId, String locationCode, Long productId, BigDecimal qty, BigDecimal pickedQty) {}

    /** Aynı depodaki BEKLEMEDE sevkiyatları tek dalgada birleştirir ve hepsinin toplamasını başlatır. */
    @Transactional
    public WmsWave createWave(Long companyId, Long userId, List<Long> outboundIds) {
        if (outboundIds == null || outboundIds.isEmpty()) {
            throw new BusinessRuleViolationException("Dalgaya en az bir sevkiyat seçin.");
        }
        List<WmsOutboundHeader> headers = new ArrayList<>();
        for (Long id : outboundIds) {
            headers.add(load(companyId, id));
        }
        Long warehouseId = headers.get(0).getWarehouseId();
        if (headers.stream().anyMatch(x -> !x.getWarehouseId().equals(warehouseId) || x.getStatus() != WmsOutboundStatus.PENDING)) {
            throw new BusinessRuleViolationException("Dalgadaki sevkiyatlar aynı depoda ve BEKLEMEDE durumunda olmalıdır.");
        }
        WmsWave wave = new WmsWave();
        wave.setCompanyId(companyId);
        wave.setWarehouseId(warehouseId);
        wave.setCreatedBy(userId);
        wave.setWaveNo("DLG-" + System.currentTimeMillis());
        wave = waveRepository.save(wave);
        for (WmsOutboundHeader x : headers) {
            x.setWaveId(wave.getId());
            headerRepository.save(x);
            startPicking(companyId, x.getId());
        }
        return wave;
    }

    /** Dalganın birleşik toplama görevleri: raf/ürün bazında toplanacak toplam, raf koduna göre (toplama rotası). */
    public List<WaveTask> waveTasks(Long companyId, Long waveId) {
        waveRepository.findByIdAndCompanyId(waveId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Dalga bulunamadı: id=" + waveId));
        Map<String, BigDecimal[]> agg = new LinkedHashMap<>();
        Map<String, Object[]> meta = new LinkedHashMap<>();
        for (WmsOutboundHeader h : headerRepository.findByCompanyIdAndWaveId(companyId, waveId)) {
            for (WmsPickLine l : pickLines(companyId, h.getId())) {
                Long productId = h.getItems().stream().filter(i -> i.getId().equals(l.getOutboundItemId()))
                        .map(WmsOutboundItem::getProductId).findFirst().orElseThrow();
                String key = l.getLocationId() + ":" + productId;
                BigDecimal[] a = agg.computeIfAbsent(key, k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                a[0] = a[0].add(l.getQty());
                a[1] = a[1].add(l.getPickedQty());
                String code = l.getLocationId() == null ? "-" : locationRepository.findById(l.getLocationId()).map(WarehouseLocation::getCode).orElse("?");
                meta.putIfAbsent(key, new Object[] {l.getLocationId(), code, productId});
            }
        }
        List<WaveTask> tasks = new ArrayList<>();
        agg.forEach((k, a) -> tasks.add(new WaveTask((Long) meta.get(k)[0], (String) meta.get(k)[1], (Long) meta.get(k)[2], a[0], a[1])));
        tasks.sort(Comparator.comparing(WaveTask::locationCode));
        return tasks;
    }
}
