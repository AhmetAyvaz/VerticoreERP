package com.serp.web;

import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.security.CurrentUser;
import com.serp.service.WarehouseLocationService;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-DEPO-005]) - adresli depo (koridor-raf-göz) + toplama listesi.
 * bkz. PROGRESS madde 138 - "Depo Lokasyon Listesi" tanım sayfası: tekil tanım + toplu sihirbaz
 * ({@code /bulk}) + guard'lı silme. Lokasyonlar arası miktar hareketleri artık Merkezi Stok Fişi
 * (LOCATION_TRANSFER) üzerinden yapılır - eski {@code POST /move} ucu KALDIRILDI.
 */
@RestController
@RequestMapping("/api/inventory/warehouse-locations")
public class WarehouseLocationController {

    private final WarehouseLocationRepository locationRepository;
    private final StockByLocationRepository stockRepository;
    private final WarehouseLocationService locationService;

    public WarehouseLocationController(WarehouseLocationRepository locationRepository,
            StockByLocationRepository stockRepository, WarehouseLocationService locationService) {
        this.locationRepository = locationRepository;
        this.stockRepository = stockRepository;
        this.locationService = locationService;
    }

    @GetMapping
    public List<WarehouseLocation> list(@RequestParam Long warehouseId) {
        return locationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(CurrentUser.get().companyId(), warehouseId);
    }

    @PostMapping
    @Transactional
    public WarehouseLocation save(@RequestBody WarehouseLocation body) {
        return locationService.save(CurrentUser.get().companyId(), body);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public void delete(@PathVariable Long id) {
        locationService.deleteLocation(CurrentUser.get().companyId(), id);
    }

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 13 - "Kendi barkodumu gireceğim" anahtarı. */
    @PutMapping("/{id}/barcode")
    @Transactional
    public WarehouseLocation setCustomBarcode(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return locationService.setCustomBarcode(CurrentUser.get().companyId(), id, body.get("barcode"));
    }

    /** bkz. madde 13 - "Sistem Barkodunu Kullan" (geri dönüş). */
    @PostMapping("/{id}/barcode/reset")
    @Transactional
    public WarehouseLocation resetToSystemBarcode(@PathVariable Long id) {
        return locationService.resetToSystemBarcode(CurrentUser.get().companyId(), id);
    }

    /** bkz. madde 13/10 - barkod okutmalı lokasyon çözümü (Lokasyon Yerleştirme atama ekranı). */
    @GetMapping("/by-barcode")
    public WarehouseLocation byBarcode(@RequestParam String barcode) {
        return locationRepository.findByCompanyIdAndBarcode(CurrentUser.get().companyId(), barcode)
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException("Bu barkoda ait bir lokasyon bulunamadı: " + barcode));
    }

    /** bkz. PROGRESS madde 138 bölüm 3 - Toplu Lokasyon Sihirbazı. */
    @PostMapping("/bulk")
    @Transactional
    public WarehouseLocationService.BulkResult bulk(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long warehouseId = num(body.get("warehouseId"));
        @SuppressWarnings("unchecked")
        List<String> zones = body.get("zones") instanceof List<?> l
                ? l.stream().map(String::valueOf).toList() : List.of();
        return locationService.bulkGenerate(companyId, warehouseId, zones,
                intOf(body.get("aisleFrom"), 1), intOf(body.get("aisleTo"), 1),
                intOf(body.get("rackFrom"), 1), intOf(body.get("rackTo"), 1),
                intOf(body.get("binFrom"), 1), intOf(body.get("binTo"), 1),
                body.get("separator") == null ? "-" : String.valueOf(body.get("separator")),
                intOf(body.get("pad"), 2),
                body.get("locationType") == null ? "BIN" : String.valueOf(body.get("locationType")),
                body.get("isPickable") == null || Boolean.parseBoolean(String.valueOf(body.get("isPickable"))));
    }

    @GetMapping("/{locationId}/stock")
    public List<StockByLocation> stockOf(@PathVariable Long locationId) {
        return stockRepository.findByCompanyIdAndLocationId(CurrentUser.get().companyId(), locationId);
    }

    /** Bir ürünün toplama listesi: hangi lokasyonlarda ne kadar var (toplanabilir lokasyonlar). */
    @GetMapping("/pick-list")
    public List<Map<String, Object>> pickList(@RequestParam Long productId) {
        Long companyId = CurrentUser.get().companyId();
        return stockRepository.findByCompanyIdAndProductId(companyId, productId).stream()
                .filter(s -> s.getQuantity().signum() > 0)
                .map(s -> {
                    var loc = locationRepository.findById(s.getLocationId()).orElse(null);
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("locationId", s.getLocationId());
                    m.put("locationCode", loc == null ? null : loc.getCode());
                    m.put("pickable", loc == null || Boolean.TRUE.equals(loc.getIsPickable()));
                    m.put("quantity", s.getQuantity());
                    return m;
                }).toList();
    }

    private static Long num(Object v) {
        return v == null ? null : Long.valueOf(String.valueOf(v).trim());
    }

    private static int intOf(Object v, int fallback) {
        if (v == null || String.valueOf(v).isBlank()) {
            return fallback;
        }
        return (int) Math.round(Double.parseDouble(String.valueOf(v).trim()));
    }
}
