package com.serp.service;

import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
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

    private final WarehouseLocationRepository locationRepository;
    private final StockByLocationRepository stockRepository;

    public WarehouseLocationService(WarehouseLocationRepository locationRepository,
            StockByLocationRepository stockRepository) {
        this.locationRepository = locationRepository;
        this.stockRepository = stockRepository;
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

    public BigDecimal balanceOf(Long companyId, Long locationId, Long productId) {
        return stockRepository.findByCompanyIdAndLocationIdAndProductId(companyId, locationId, productId)
                .map(StockByLocation::getQuantity)
                .orElse(BigDecimal.ZERO);
    }

    // ─────────────────────────── toplu sihirbaz ───────────────────────────

    public record BulkResult(int created, int skipped, List<String> codes) {}

    /**
     * Bölge listesi + koridor/raf/göz aralıklarından tüm kombinasyonları
     * {@code {zone}{sep}{aisle}{sep}{rack}{sep}{bin}} formatında üretir (aralık uçları dahil, pad'li).
     * {@code UNIQUE(company_id, warehouse_id, code)} çakışanlar atlanır.
     */
    @Transactional
    public BulkResult bulkGenerate(Long companyId, Long warehouseId, List<String> zones,
            int aisleFrom, int aisleTo, int rackFrom, int rackTo, int binFrom, int binTo,
            String separator, int pad, String locationType, boolean isPickable) {
        if (warehouseId == null) {
            throw new BusinessRuleViolationException("Depo seçilmelidir.");
        }
        if (zones == null || zones.isEmpty()) {
            throw new BusinessRuleViolationException("En az bir bölge girilmelidir.");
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

        String type = (locationType == null || locationType.isBlank()) ? "BIN" : locationType.trim().toUpperCase();
        int created = 0, skipped = 0;
        List<String> codes = new ArrayList<>();
        for (String zoneRaw : zones) {
            String zone = zoneRaw.trim();
            if (zone.isEmpty()) {
                continue;
            }
            for (int a = aFrom; a <= aTo; a++) {
                for (int r = rFrom; r <= rTo; r++) {
                    for (int b = bFrom; b <= bTo; b++) {
                        String code = zone + sep + pad(a, width) + sep + pad(r, width) + sep + pad(b, width);
                        if (locationRepository.findByCompanyIdAndWarehouseIdAndCode(companyId, warehouseId, code).isPresent()) {
                            skipped++;
                            continue;
                        }
                        WarehouseLocation loc = new WarehouseLocation();
                        loc.setCompanyId(companyId);
                        loc.setWarehouseId(warehouseId);
                        loc.setCode(code);
                        loc.setLocationType(type);
                        loc.setIsPickable(isPickable);
                        locationRepository.save(loc);
                        created++;
                        codes.add(code);
                    }
                }
            }
        }
        return new BulkResult(created, skipped, codes);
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
