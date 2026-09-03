package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.StockLotService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001/002/003]) - parti/seri stok sorgu + SKT
 * yaklaşan/geçen stok raporu + ürün izlenebilirlik (traceability). */
@RestController
@RequestMapping("/api/inventory/stock-lots")
public class StockLotController {

    private final StockLotService stockLotService;
    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;

    public StockLotController(StockLotService stockLotService, ProductRepository productRepository,
            WarehouseRepository warehouseRepository) {
        this.stockLotService = stockLotService;
        this.productRepository = productRepository;
        this.warehouseRepository = warehouseRepository;
    }

    @GetMapping
    public List<Map<String, Object>> byProduct(@RequestParam Long productId) {
        Long companyId = CurrentUser.get().companyId();
        return stockLotService.lotsForProduct(companyId, productId).stream().map(l -> view(l, companyId)).toList();
    }

    /** SKT'si {@code days} gün içinde dolacak veya dolmuş partiler (varsayılan INV_EXPIRY_WARN_DAYS). */
    @GetMapping("/expiring")
    public List<Map<String, Object>> expiring(@RequestParam(required = false) Integer days) {
        Long companyId = CurrentUser.get().companyId();
        return stockLotService.expiringStock(companyId, days).stream().map(l -> view(l, companyId)).toList();
    }

    private Map<String, Object> view(StockLot l, Long companyId) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", l.getId());
        m.put("productId", l.getProductId());
        m.put("productName", productRepository.findById(l.getProductId()).map(Product::getProductName).orElse("#" + l.getProductId()));
        m.put("warehouseId", l.getWarehouseId());
        m.put("warehouseName", l.getWarehouseId() == null ? null
                : warehouseRepository.findById(l.getWarehouseId()).map(w -> w.getWarehouseName()).orElse(null));
        m.put("lotNo", l.getLotNo());
        m.put("serialNo", l.getSerialNo());
        m.put("productionDate", l.getProductionDate());
        m.put("expiryDate", l.getExpiryDate());
        m.put("qtyOnHand", l.getQtyOnHand());
        m.put("supplierBatchRef", l.getSupplierBatchRef());
        m.put("status", l.getStatus());
        m.put("daysToExpiry", l.getExpiryDate() == null ? null
                : java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), l.getExpiryDate()));
        return m;
    }
}
