package com.serp.web.wms;

import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. PROGRESS madde 141 FAZ 5 - Depo Doluluk Raporu (`/wms/reports/capacity`) ve Lokasyon Stok
 * Raporu (`/wms/reports/location-inventory`). Salt-okunur - mevcut `stock_by_location`/
 * `warehouse_locations` tablolarını (madde 138) OKUR, hiçbir yeni sorgu motoru İCAT EDİLMEDİ. */
@RestController
@RequestMapping("/api/wms/reports")
public class WmsReportController {

    private final WarehouseRepository warehouseRepository;
    private final WarehouseLocationRepository warehouseLocationRepository;
    private final StockByLocationRepository stockByLocationRepository;
    private final ProductRepository productRepository;

    public WmsReportController(
            WarehouseRepository warehouseRepository,
            WarehouseLocationRepository warehouseLocationRepository,
            StockByLocationRepository stockByLocationRepository,
            ProductRepository productRepository) {
        this.warehouseRepository = warehouseRepository;
        this.warehouseLocationRepository = warehouseLocationRepository;
        this.stockByLocationRepository = stockByLocationRepository;
        this.productRepository = productRepository;
    }

    @GetMapping("/capacity")
    public List<WmsCapacityReportRow> capacity() {
        Long companyId = CurrentUser.get().companyId();
        List<Warehouse> warehouses = warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId);
        List<StockByLocation> balances = stockByLocationRepository.findByCompanyId(companyId);
        Map<Long, Long> occupiedByLocation = balances.stream()
                .filter(b -> b.getQuantity() != null && b.getQuantity().signum() > 0)
                .map(StockByLocation::getLocationId).distinct()
                .collect(Collectors.groupingBy(id -> id, Collectors.counting()));

        return warehouses.stream().map(w -> {
            List<WarehouseLocation> locations = warehouseLocationRepository
                    .findByCompanyIdAndWarehouseIdOrderByCodeAsc(companyId, w.getId());
            int total = locations.size();
            long occupied = locations.stream().filter(l -> occupiedByLocation.containsKey(l.getId())).count();
            double pct = total == 0 ? 0.0 : (occupied * 100.0) / total;
            return new WmsCapacityReportRow(w.getId(), w.getWarehouseName(), total, (int) occupied, Math.round(pct * 10) / 10.0);
        }).toList();
    }

    @GetMapping("/location-inventory")
    public List<WmsLocationInventoryRow> locationInventory(@RequestParam(required = false) Long warehouseId) {
        Long companyId = CurrentUser.get().companyId();
        List<Warehouse> warehouses = warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId);
        Map<Long, Warehouse> warehouseById = warehouses.stream().collect(Collectors.toMap(Warehouse::getId, Function.identity()));

        List<WarehouseLocation> locations = warehouseId != null
                ? warehouseLocationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(companyId, warehouseId)
                : warehouses.stream()
                        .flatMap(w -> warehouseLocationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(companyId, w.getId()).stream())
                        .toList();
        Map<Long, WarehouseLocation> locationById = locations.stream().collect(Collectors.toMap(WarehouseLocation::getId, Function.identity()));

        List<StockByLocation> balances = stockByLocationRepository.findByCompanyId(companyId).stream()
                .filter(b -> locationById.containsKey(b.getLocationId()) && b.getQuantity() != null && b.getQuantity().signum() > 0)
                .toList();
        Map<Long, String> productNames = new HashMap<>();
        Map<Long, String> productUnits = new HashMap<>();
        productRepository.findAllById(balances.stream().map(StockByLocation::getProductId).distinct().toList())
                .forEach(p -> {
                    productNames.put(p.getId(), p.getProductName());
                    productUnits.put(p.getId(), p.getUnit());
                });

        return balances.stream().map(b -> {
            WarehouseLocation loc = locationById.get(b.getLocationId());
            Warehouse w = warehouseById.get(loc.getWarehouseId());
            return new WmsLocationInventoryRow(
                    loc.getWarehouseId(), w == null ? null : w.getWarehouseName(),
                    loc.getId(), loc.getCode(), loc.getLocationType(),
                    b.getProductId(), productNames.get(b.getProductId()), productUnits.get(b.getProductId()),
                    b.getQuantity());
        }).sorted((a, c) -> a.locationCode().compareTo(c.locationCode())).toList();
    }
}
