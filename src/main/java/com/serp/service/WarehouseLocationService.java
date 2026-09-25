package com.serp.service;

import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 138 - adresli depo lokasyon yönetimi (tanım + toplu sihirbaz + bakiye).
 * Lokasyonlar arası tüm miktar hareketleri artık Merkezi Stok Fişi (LOCATION_TRANSFER türü)
 * üzerinden {@link StockVoucherService} tarafından çağrılır - eski {@code /move} ucu kaldırıldı.
 */
@Service
public class WarehouseLocationService {

    /** Toplu sihirbazın tek çağrıda üretebileceği azami kombinasyon. */
    private static final int BULK_MAX = 2000;

    /** bkz. {@link #adjustBalanceIfLocationRequired} - normal (staged olmayan) belge akışlarının
     * gerçek bir lokasyon bilmediği durumda düştüğü sentetik "genel" lokasyon kodu. */
    private static final String DEFAULT_LOCATION_CODE = "GENEL";

    /** bkz. canlı bulgu (kullanıcı) - ZONE → AISLE → RACK → CABINET/DRAWER (aynı derinlik,
     * ikisi de RACK-altı kap) → BIN (yaprak) hiyerarşisi; bir çocuğun derinliği ebeveyninden
     * KESİN OLARAK büyük olmalı (döngü de bu sayede otomatik engellenir - bir düğüm hiçbir
     * zaman kendi altındaki bir düğümün ebeveyni olamaz, derinlik tek yönlü artar). */
    private static final Map<String, Integer> LOCATION_TYPE_LEVEL =
            Map.of("ZONE", 0, "AISLE", 1, "RACK", 2, "CABINET", 3, "DRAWER", 3, "BIN", 4);

    private final WarehouseLocationRepository locationRepository;
    private final StockByLocationRepository stockRepository;
    private final WarehouseRepository warehouseRepository;

    private final ParameterResolver parameterResolver;
    private final WarnAndAllowChannelService warnAndAllowChannelService;

    public WarehouseLocationService(WarehouseLocationRepository locationRepository,
            StockByLocationRepository stockRepository, WarehouseRepository warehouseRepository,
            ParameterResolver parameterResolver, WarnAndAllowChannelService warnAndAllowChannelService) {
        this.parameterResolver = parameterResolver;
        this.warnAndAllowChannelService = warnAndAllowChannelService;
        this.locationRepository = locationRepository;
        this.stockRepository = stockRepository;
        this.warehouseRepository = warehouseRepository;
    }

    /** bkz. canlı bulgu (kullanıcı) - "Lokasyon Takibi Gerekli mi?" işaretli olmayan bir depoya
     * yeni lokasyon eklenememeli (checkbox eskiden hiçbir yerde gate etmiyordu - ne FE'de ne
     * BE'de). Yalnızca YENİ oluşturmayı engeller; checkbox sonradan kapatılsa bile var olan
     * lokasyonlar düzenlenebilir/silinebilir kalır (temizlik amaçlı). */
    public void assertLocationTrackingEnabled(Long companyId, Long warehouseId) {
        if (warehouseId == null) {
            throw new BusinessRuleViolationException("Depo seçilmelidir.");
        }
        Warehouse w = warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(warehouseId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Depo bulunamadı: id=" + warehouseId));
        if (!Boolean.TRUE.equals(w.getIsLocationRequired())) {
            throw new BusinessRuleViolationException(
                    "\"" + w.getWarehouseName() + "\" deposunda \"Lokasyon Takibi Gerekli mi?\" işaretli değil - "
                            + "önce depo düzenleme ekranından bu ayarı açın.");
        }
    }

    /** bkz. canlı bulgu (kullanıcı) - bir üst lokasyondan daha "sığ" bir tip altına eklenemez
     * (örn. bir BIN'in altına ZONE eklenemez). {@code parentId} null ise (kök düğüm) serbesttir. */
    private void assertValidParentType(Long companyId, Long warehouseId, String childType, Long parentId) {
        if (parentId == null) {
            return;
        }
        WarehouseLocation parent = locationRepository.findById(parentId)
                .filter(l -> companyId.equals(l.getCompanyId()) && warehouseId.equals(l.getWarehouseId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Üst lokasyon bulunamadı: #" + parentId));
        int parentLevel = LOCATION_TYPE_LEVEL.getOrDefault(parent.getLocationType(), -1);
        int childLevel = LOCATION_TYPE_LEVEL.getOrDefault(childType, -1);
        if (childLevel <= parentLevel) {
            throw new BusinessRuleViolationException(
                    childType + " tipi, " + parent.getLocationType() + " (" + parent.getCode()
                            + ") altına eklenemez - alt lokasyon üst lokasyondan daha DERİN bir tipte olmalıdır "
                            + "(ZONE > AISLE > RACK > CABINET/DRAWER > BIN).");
        }
    }

    // ─────────────────────────── lokasyon bakiye ───────────────────────────

    /** Bir lokasyondaki bir ürünün miktarını {@code delta} kadar değiştirir (upsert). Negatife
     * düşerse iş kuralı ihlali fırlatır. */
    @Transactional
    public void adjustBalance(Long companyId, Long locationId, Long productId, BigDecimal delta) {
        StockByLocation s = stockRepository
                .findByCompanyIdAndLocationIdAndProductId(companyId, locationId, productId)
                .orElseGet(() -> {
                    StockByLocation n = new StockByLocation();
                    n.setCompanyId(companyId);
                    n.setLocationId(locationId);
                    n.setProductId(productId);
                    return n;
                });
        BigDecimal next = s.getQuantity().add(delta);
        if (next.signum() < 0) {
            WarehouseLocation loc = locationRepository.findById(locationId).orElse(null);
            String code = loc == null ? ("#" + locationId) : loc.getCode();
            throw new BusinessRuleViolationException(
                    "Lokasyon stoğu negatife düşemez (" + code + ", kalan: " + s.getQuantity() + ")");
        }
        s.setQuantity(next);
        s.setUpdatedAt(LocalDateTime.now());
        stockRepository.save(s);
    }

    /** Lokasyona {@code addQty} eklenince tanımlı azami kapasite aşılıyorsa WMS_CAPACITY_POLICY uygulanır
     * (BLOCK: hata, WARN_AND_ALLOW: uyarı kaydı + izin, OFF: kontrol yok). Kapasite tanımsızsa kontrol yoktur. */
    public void assertCapacity(Long companyId, Long locationId, BigDecimal addQty) {
        WarehouseLocation loc = locationRepository.findById(locationId)
                .filter(l -> companyId.equals(l.getCompanyId())).orElse(null);
        if (loc == null || loc.getMaxCapacityQty() == null || addQty == null || addQty.signum() <= 0) {
            return;
        }
        String policy = parameterResolver.resolveString(companyId, "WMS_CAPACITY_POLICY",
                com.serp.domain.parameter.ScopeContext.warehouse(loc.getWarehouseId()), java.time.LocalDate.now(), "WARN_AND_ALLOW");
        if ("OFF".equalsIgnoreCase(policy)) {
            return;
        }
        BigDecimal current = stockRepository.findByCompanyIdAndLocationId(companyId, locationId).stream()
                .map(StockByLocation::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal after = current.add(addQty);
        if (after.compareTo(loc.getMaxCapacityQty()) <= 0) {
            return;
        }
        String detail = "Lokasyon " + loc.getCode() + " kapasitesi aşılıyor: " + after.stripTrailingZeros().toPlainString()
                + " / " + loc.getMaxCapacityQty().stripTrailingZeros().toPlainString();
        if ("BLOCK".equalsIgnoreCase(policy)) {
            throw new BusinessRuleViolationException(detail + " (Lokasyon Kapasite Politikası: Engelle).");
        }
        warnAndAllowChannelService.warn(companyId, "WMS_CAPACITY_EXCEEDED", detail, "WarehouseLocation", locationId, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.StockByLocationLotRepository lotRepository;

    /** Lot takipli ürünün raf bazında lot kırılımını {@code delta} kadar değiştirir (toplam bakiye {@link #adjustBalance} ile ayrıca tutulur). */
    @Transactional
    public void adjustLotBalance(Long companyId, Long locationId, Long productId, String lotNo, java.time.LocalDate expiry, BigDecimal delta) {
        if (lotNo == null || lotNo.isBlank() || delta == null || delta.signum() == 0) {
            return;
        }
        com.serp.domain.inventory.StockByLocationLot row = lotRepository
                .findByCompanyIdAndLocationIdAndProductIdAndLotNo(companyId, locationId, productId, lotNo)
                .orElseGet(() -> {
                    var n = new com.serp.domain.inventory.StockByLocationLot();
                    n.setCompanyId(companyId);
                    n.setLocationId(locationId);
                    n.setProductId(productId);
                    n.setLotNo(lotNo);
                    n.setExpiryDate(expiry);
                    return n;
                });
        BigDecimal next = row.getQuantity().add(delta);
        if (next.signum() < 0) {
            throw new BusinessRuleViolationException("Lokasyondaki lot stoğu negatife düşemez (lot " + lotNo + ", kalan: " + row.getQuantity() + ")");
        }
        row.setQuantity(next);
        if (row.getExpiryDate() == null) {
            row.setExpiryDate(expiry);
        }
        lotRepository.save(row);
    }

    public BigDecimal balanceOf(Long companyId, Long locationId, Long productId) {
        return stockRepository.findByCompanyIdAndLocationIdAndProductId(companyId, locationId, productId)
                .map(StockByLocation::getQuantity)
                .orElse(BigDecimal.ZERO);
    }

    /** bkz. PROGRESS madde 171 - canlı bulgu: "Lokasyon Takibi Gerekli mi?" açık ama Mal Kabul/
     * Sevkiyat zemini KAPALI bir depoda, normal (staged olmayan) belge akışları (İrsaliye/Fatura/
     * Fiş) hiçbir zaman bir lokasyon seçmiyor - kalemlerinde lokasyon alanı hiç yok - dolayısıyla
     * {@code stock_by_location} hiç güncellenmiyordu ({@code current_stock} doğruydu ama lokasyon
     * envanteri/kapasite raporları hep boş/%0 görünüyordu). {@code WmsInboundService}/{@code
     * WmsOutboundService}'in STAGING-IN/STAGING-OUT sentetik lokasyon deseniyle AYNI mantık: depo
     * lokasyon takipli ama kalem düzeyinde gerçek bir lokasyon bilinmiyorsa, bakiye genel bir
     * "GENEL" (sentetik, seçilemez/{@code isPickable=false}) lokasyona yazılır - en azından toplam
     * DOĞRU kalır, depo görevlisi sonradan Lokasyon Transferi ile fiili rafa dağıtabilir. Depo
     * lokasyon takipli DEĞİLSE hiçbir şey yapılmaz (no-op, mevcut davranış korunur). */
    @Transactional
    public void adjustBalanceIfLocationRequired(Long companyId, Long warehouseId, Long productId, BigDecimal delta) {
        if (warehouseId == null || delta == null || delta.signum() == 0) {
            return;
        }
        Warehouse w = warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(warehouseId, companyId).orElse(null);
        if (w == null || !Boolean.TRUE.equals(w.getIsLocationRequired())) {
            return;
        }
        Long locationId = getOrCreateNamedLocation(companyId, warehouseId, DEFAULT_LOCATION_CODE);
        adjustBalance(companyId, locationId, productId, delta);
    }

    private Long getOrCreateNamedLocation(Long companyId, Long warehouseId, String code) {
        return locationRepository.findByCompanyIdAndWarehouseIdAndCode(companyId, warehouseId, code)
                .map(WarehouseLocation::getId)
                .orElseGet(() -> {
                    WarehouseLocation loc = new WarehouseLocation();
                    loc.setCompanyId(companyId);
                    loc.setWarehouseId(warehouseId);
                    loc.setCode(code);
                    loc.setLocationType("ZONE");
                    loc.setIsPickable(false);
                    return locationRepository.save(loc).getId();
                });
    }

    // ─────────────────────────── tekil oluşturma/düzenleme ───────────────────────────

    /** bkz. {@link #assertLocationTrackingEnabled}/{@link #assertValidParentType} - tek giriş
     * noktası (hem yeni oluşturma hem düzenleme {@code WarehouseLocationController#save}
     * üzerinden buraya gelir). Düzenlemede (id dolu) tracking-kapalı guard'ı ATLANIR - checkbox
     * sonradan kapatılsa bile mevcut lokasyonlar düzenlenebilir kalmalı. */
    @Transactional
    public WarehouseLocation save(Long companyId, WarehouseLocation body) {
        boolean isNew = body.getId() == null;
        if (isNew) {
            assertLocationTrackingEnabled(companyId, body.getWarehouseId());
        }
        assertValidParentType(companyId, body.getWarehouseId(), body.getLocationType(), body.getParentId());
        body.setCompanyId(companyId);
        if (!isNew) {
            // bkz. madde 13 - barkod alanları AYRI, adanmış bir akıştan yönetilir (bkz.
            // setCustomBarcode/resetToSystemBarcode) - normal düzenleme formu (kod/tip/parent/
            // pickable/active) barkodu ETKİLEMEZ; istemcinin eski/stale barkod state'i göndererek
            // yanlışlıkla üzerine yazmasını önlemek için mevcut DB değerleri korunur.
            WarehouseLocation existing = locationRepository.findById(body.getId())
                    .filter(l -> companyId.equals(l.getCompanyId()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Lokasyon bulunamadı: #" + body.getId()));
            body.setBarcode(existing.getBarcode());
            body.setGeneratedBarcode(existing.getGeneratedBarcode());
            body.setIsSystemBarcode(existing.getIsSystemBarcode());
        }
        WarehouseLocation saved = locationRepository.save(body);
        if (isNew) {
            applyGeneratedBarcode(saved);
            saved = locationRepository.save(saved);
        }
        return saved;
    }

    // ─────────────────────────── barkod ───────────────────────────

    /** bkz. madde 13 - "Kendi barkodumu gireceğim" anahtarı açılınca çağrılır. Sistem barkodu
     * ({@code generatedBarcode}) KAYBOLMAZ, yalnızca aktif {@code barcode} değeri değişir. */
    @Transactional
    public WarehouseLocation setCustomBarcode(Long companyId, Long id, String customBarcode) {
        WarehouseLocation loc = locationRepository.findById(id)
                .filter(l -> companyId.equals(l.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Lokasyon bulunamadı: #" + id));
        if (customBarcode == null || customBarcode.isBlank()) {
            throw new BusinessRuleViolationException("Barkod değeri boş olamaz.");
        }
        String trimmed = customBarcode.trim();
        locationRepository.findByCompanyIdAndBarcode(companyId, trimmed)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new BusinessRuleViolationException("Bu barkod başka bir lokasyonda kullanılıyor: " + other.getCode());
                });
        loc.setBarcode(trimmed);
        loc.setIsSystemBarcode(false);
        return locationRepository.save(loc);
    }

    /** bkz. madde 13 - "Sistem Barkodunu Kullan" ile geri dönüş. */
    @Transactional
    public WarehouseLocation resetToSystemBarcode(Long companyId, Long id) {
        WarehouseLocation loc = locationRepository.findById(id)
                .filter(l -> companyId.equals(l.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Lokasyon bulunamadı: #" + id));
        if (loc.getGeneratedBarcode() == null) {
            applyGeneratedBarcode(loc);
        } else {
            loc.setBarcode(loc.getGeneratedBarcode());
            loc.setIsSystemBarcode(true);
        }
        return locationRepository.save(loc);
    }

    private void applyGeneratedBarcode(WarehouseLocation loc) {
        String generated = autoBarcode(loc.getId());
        loc.setBarcode(generated);
        loc.setGeneratedBarcode(generated);
        loc.setIsSystemBarcode(true);
    }

    /** bkz. {@code ProductController#autoEan13Barcode} - AYNI MOD10 algoritması; "210" ön-eki
     * ürünlerin "200" ön-ekinden GÖRSEL olarak ayrışsın diye (bkz. madde 13). */
    private static String autoBarcode(Long locationId) {
        String base12 = String.format("210%09d", locationId % 1_000_000_000L);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = base12.charAt(i) - '0';
            sum += (i % 2 == 0) ? d : d * 3;
        }
        int check = (10 - (sum % 10)) % 10;
        return base12 + check;
    }

    // ─────────────────────────── toplu sihirbaz ───────────────────────────

    public record BulkResult(int created, int skipped, List<String> codes) {}

    /**
     * Bölge listesi + koridor/raf/göz aralıklarından tüm kombinasyonları
     * {@code {zone}{sep}{aisle}{sep}{rack}{sep}{bin}} formatında üretir (aralık uçları dahil, pad'li).
     *
     * <p>bkz. PROGRESS madde 144/7 - eskiden yalnızca DÜZ yaprak (BIN) kayıtları
     * {@code parent_id = NULL} ile üretiliyordu, bu yüzden liste ekranının ağacında (parent_id
     * bazlı) iç içe GÖRÜNMÜYORLARDI. Artık her kombinasyon için ara düğümler
     * (Bölge → Koridor → Raf → Göz) manuel oluşturma mimarisiyle AYNI parent-child zinciriyle
     * upsert edilir (kod bazında tekilleştirilir - mevcut/manuel düğümler yeniden kullanılır).
     */
    @Transactional
    public BulkResult bulkGenerate(Long companyId, Long warehouseId, List<String> zones,
            int aisleFrom, int aisleTo, int rackFrom, int rackTo, int binFrom, int binTo,
            String separator, int pad, String locationType, boolean isPickable) {
        assertLocationTrackingEnabled(companyId, warehouseId);
        if (zones == null || zones.isEmpty()) {
            throw new BusinessRuleViolationException("En az bir bölge girilmelidir.");
        }
        String leafTypeUpper = (locationType == null || locationType.isBlank()) ? "BIN" : locationType.trim().toUpperCase();
        // bkz. assertValidParentType - ara düğümler HER ZAMAN ZONE→AISLE→RACK sırasıyla sabit
        // üretilir (aşağıda), bu yüzden yaprak tipi RACK'ten (seviye 2) DAHA DERİN olmalı.
        if (LOCATION_TYPE_LEVEL.getOrDefault(leafTypeUpper, -1) <= LOCATION_TYPE_LEVEL.get("RACK")) {
            throw new BusinessRuleViolationException(
                    "Toplu sihirbazda yaprak tipi yalnızca CABINET/DRAWER/BIN olabilir (ara düğümler zaten "
                            + "ZONE/AISLE/RACK olarak üretilir): " + leafTypeUpper);
        }
        String sep = separator == null ? "-" : separator;
        int width = Math.max(1, pad);
        int aFrom = Math.min(aisleFrom, aisleTo), aTo = Math.max(aisleFrom, aisleTo);
        int rFrom = Math.min(rackFrom, rackTo), rTo = Math.max(rackFrom, rackTo);
        int bFrom = Math.min(binFrom, binTo), bTo = Math.max(binFrom, binTo);

        long combos = (long) zones.size() * (aTo - aFrom + 1) * (rTo - rFrom + 1) * (bTo - bFrom + 1);
        if (combos > BULK_MAX) {
            throw new BusinessRuleViolationException(
                    "Tek seferde en fazla " + BULK_MAX + " lokasyon üretilebilir (istenen: " + combos + ").");
        }

        String leafType = leafTypeUpper;
        // kod → düğüm önbelleği (mevcutlar dahil) - tekrarlı DB sorgusunu ve mükerrer INSERT'i önler.
        java.util.Map<String, WarehouseLocation> byCode = new java.util.HashMap<>();
        for (WarehouseLocation existing : locationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(companyId, warehouseId)) {
            byCode.put(existing.getCode(), existing);
        }
        int[] createdCount = {0};
        int createdLeaves = 0, skippedLeaves = 0;
        List<String> leafCodes = new ArrayList<>();

        for (String zoneRaw : zones) {
            String zone = zoneRaw.trim();
            if (zone.isEmpty()) {
                continue;
            }
            for (int a = aFrom; a <= aTo; a++) {
                for (int r = rFrom; r <= rTo; r++) {
                    for (int b = bFrom; b <= bTo; b++) {
                        WarehouseLocation zoneNode = upsertNode(byCode, createdCount, companyId, warehouseId,
                                zone, "ZONE", null, false);
                        WarehouseLocation aisleNode = upsertNode(byCode, createdCount, companyId, warehouseId,
                                zone + sep + pad(a, width), "AISLE", zoneNode.getId(), false);
                        WarehouseLocation rackNode = upsertNode(byCode, createdCount, companyId, warehouseId,
                                zone + sep + pad(a, width) + sep + pad(r, width), "RACK", aisleNode.getId(), false);
                        String leafCode = zone + sep + pad(a, width) + sep + pad(r, width) + sep + pad(b, width);
                        int before = createdCount[0];
                        upsertNode(byCode, createdCount, companyId, warehouseId,
                                leafCode, leafType, rackNode.getId(), isPickable);
                        if (createdCount[0] > before) {
                            createdLeaves++;
                            leafCodes.add(leafCode);
                        } else {
                            skippedLeaves++;
                        }
                    }
                }
            }
        }
        // "created" = yeni yaprak (göz) sayısı; ara düğüm sayısını ayrı raporlamak yerine
        // kullanıcıya anlamlı olan yaprak sayısını döndürüyoruz (mesaj deseni değişmez).
        return new BulkResult(createdLeaves, skippedLeaves, leafCodes);
    }

    /** Kod bazında get-or-create; yeni oluşturulan her düğümde {@code createdCount[0]++}. Mevcut
     * bir düğümün {@code parent_id}'si NULL ve beklenen bir parent varsa (eski düz sihirbaz
     * kalıntısı / manuel giriş), zincire bağlanır. */
    private WarehouseLocation upsertNode(java.util.Map<String, WarehouseLocation> byCode, int[] createdCount,
            Long companyId, Long warehouseId, String code, String type, Long parentId, boolean isPickable) {
        WarehouseLocation node = byCode.get(code);
        if (node != null) {
            if (parentId != null && node.getParentId() == null) {
                node.setParentId(parentId);
                node = locationRepository.save(node);
                byCode.put(code, node);
            }
            return node;
        }
        node = new WarehouseLocation();
        node.setCompanyId(companyId);
        node.setWarehouseId(warehouseId);
        node.setCode(code);
        node.setLocationType(type);
        node.setParentId(parentId);
        node.setIsPickable(isPickable);
        node = locationRepository.save(node);
        // bkz. madde 13 - Toplu Sihirbaz da tekil oluşturmayla AYNI şekilde otomatik barkod üretir.
        applyGeneratedBarcode(node);
        node = locationRepository.save(node);
        byCode.put(code, node);
        createdCount[0]++;
        return node;
    }

    private static String pad(int n, int width) {
        return String.format("%0" + width + "d", n);
    }

    // ─────────────────────────── silme (guard'lı) ───────────────────────────

    @Transactional
    public void deleteLocation(Long companyId, Long id) {
        WarehouseLocation loc = locationRepository.findById(id)
                .filter(l -> companyId.equals(l.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Lokasyon bulunamadı: #" + id));
        boolean hasBalance = stockRepository.findByCompanyIdAndLocationId(companyId, id).stream()
                .anyMatch(s -> s.getQuantity().signum() != 0);
        if (hasBalance) {
            throw new BusinessRuleViolationException("Stok bakiyesi olan lokasyon silinemez: " + loc.getCode());
        }
        boolean hasChildren = locationRepository
                .findByCompanyIdAndWarehouseIdOrderByCodeAsc(companyId, loc.getWarehouseId()).stream()
                .anyMatch(l -> id.equals(l.getParentId()));
        if (hasChildren) {
            throw new BusinessRuleViolationException("Alt lokasyonu olan lokasyon silinemez: " + loc.getCode());
        }
        locationRepository.delete(loc);
    }
}
