package com.serp.web;

import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-DEPO-005]) - adresli depo (koridor-raf-göz) + yerleştirme/toplama. */
@RestController
@RequestMapping("/api/inventory/warehouse-locations")
public class WarehouseLocationController {

    private final WarehouseLocationRepository locationRepository;
    private final StockByLocationRepository stockRepository;

    public WarehouseLocationController(WarehouseLocationRepository locationRepository, StockByLocationRepository stockRepository) {
        this.locationRepository = locationRepository;
        this.stockRepository = stockRepository;
    }

    @GetMapping
    public List<WarehouseLocation> list(@RequestParam Long warehouseId) {
        return locationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(CurrentUser.get().companyId(), warehouseId);
    }

    @PostMapping
    @Transactional
    public WarehouseLocation save(@RequestBody WarehouseLocation body) {
        body.setCompanyId(CurrentUser.get().companyId());
        return locationRepository.save(body);
    }

    @GetMapping("/{locationId}/stock")
    public List<StockByLocation> stockOf(@PathVariable Long locationId) {
        return stockRepository.findByCompanyIdAndLocationId(CurrentUser.get().companyId(), locationId);
    }

    /** Yerleştirme (put-away) veya lokasyonlar arası taşıma. */
    @PostMapping("/move")
    @Transactional
    public Map<String, Object> move(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long productId = Long.valueOf(String.valueOf(body.get("productId")));
        BigDecimal qty = new BigDecimal(String.valueOf(body.get("quantity")));
        Long fromId = body.get("fromLocationId") == null ? null : Long.valueOf(String.valueOf(body.get("fromLocationId")));
        Long toId = body.get("toLocationId") == null ? null : Long.valueOf(String.valueOf(body.get("toLocationId")));
        if (fromId != null) {
            adjust(companyId, fromId, productId, qty.negate());
        }
        if (toId != null) {
            adjust(companyId, toId, productId, qty);
        }
        return Map.of("ok", true);
    }

    private void adjust(Long companyId, Long locationId, Long productId, BigDecimal delta) {
        StockByLocation s = stockRepository.findByCompanyIdAndLocationIdAndProductId(companyId, locationId, productId)
                .orElseGet(() -> {
                    StockByLocation n = new StockByLocation();
                    n.setCompanyId(companyId);
                    n.setLocationId(locationId);
                    n.setProductId(productId);
                    return n;
                });
        BigDecimal next = s.getQuantity().add(delta);
        if (next.signum() < 0) {
            throw new BusinessRuleViolationException("Lokasyon stoğu negatife düşemez (lokasyon #" + locationId + ")");
        }
        s.setQuantity(next);
        s.setUpdatedAt(LocalDateTime.now());
        stockRepository.save(s);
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
}
