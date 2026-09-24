package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.StockScrapDocument;
import com.serp.domain.inventory.StockScrapItem;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.vansales.Vehicle;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.VehicleRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 201 - canlı bulgu (bug-hunting fork'u, 29. tur): madde 171'in kurduğu
 * "her stok hareketinin yanında {@code stock_by_location} de güncellenir" deseni iki serviste
 * daha hiç uygulanmamıştı: {@code StockScrapService} (Fire/Zayi/İmha - iptal/ters-kayıt metodu
 * da YOK, dolayısıyla kalıcı) ve {@code VehicleReconciliationService} (araç mutabakat düzeltmesi,
 * her iki yön).
 */
@SpringBootTest
@Transactional
class Madde201ScrapAndVehicleReconLocationSyncTest {

    private static final Long COMPANY = 1L;

    @Autowired StockScrapService stockScrapService;
    @Autowired VehicleReconciliationService vehicleReconciliationService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired VehicleRepository vehicleRepository;
    @Autowired WarehouseLocationRepository warehouseLocationRepository;
    @Autowired StockByLocationRepository stockByLocationRepository;

    private long seq = System.nanoTime() % 100000;

    private BigDecimal genelLocBalance(Long warehouseId, Long productId) {
        Long locId = warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(COMPANY, warehouseId, "GENEL")
                .map(l -> l.getId()).orElse(null);
        if (locId == null) {
            return BigDecimal.ZERO;
        }
        return stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, locId, productId)
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO);
    }

    private void seedGenelLocation(Long warehouseId, Long productId, String qty) {
        com.serp.domain.inventory.WarehouseLocation loc = warehouseLocationRepository
                .findByCompanyIdAndWarehouseIdAndCode(COMPANY, warehouseId, "GENEL")
                .orElseGet(() -> {
                    com.serp.domain.inventory.WarehouseLocation l = new com.serp.domain.inventory.WarehouseLocation();
                    l.setCompanyId(COMPANY);
                    l.setWarehouseId(warehouseId);
                    l.setCode("GENEL");
                    l.setLocationType("GENERAL");
                    l.setIsPickable(false);
                    return warehouseLocationRepository.save(l);
                });
        StockByLocation bal = stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, loc.getId(), productId)
                .orElseGet(() -> {
                    StockByLocation b = new StockByLocation();
                    b.setCompanyId(COMPANY);
                    b.setLocationId(loc.getId());
                    b.setProductId(productId);
                    b.setQuantity(BigDecimal.ZERO);
                    return b;
                });
        bal.setQuantity(new BigDecimal(qty));
        stockByLocationRepository.save(bal);
    }

    @Test
    void stockScrap_onLocationRequiredWarehouse_syncsGenelLocation() {
        Product product = persistProduct("30");
        Warehouse warehouse = persistLocationWarehouse();
        seedGenelLocation(warehouse.getId(), product.getId(), "30");

        StockScrapDocument doc = new StockScrapDocument();
        doc.setWarehouseId(warehouse.getId());
        doc.setReasonCode("HASAR");
        doc.setDocumentDate(LocalDate.now());
        doc.setVatAdjustment(false);
        StockScrapItem item = new StockScrapItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("8"));
        item.setUnitCost(new BigDecimal("10"));

        stockScrapService.create(COMPANY, doc, List.of(item), 1L);

        // BUG fixed: eskiden GENEL lokasyon hiç düşmezdi (bu serviste iptal/ters-kayıt de YOK,
        // dolayısıyla eskiden bu sapma KALICIYDI).
        assertThat(genelLocBalance(warehouse.getId(), product.getId())).isEqualByComparingTo("22");
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("22");
    }

    @Test
    void vehicleReconciliation_deficit_onLocationRequiredWarehouse_syncsGenelLocation() {
        Product product = persistProduct("20");
        Warehouse warehouse = persistLocationWarehouse();
        seedGenelLocation(warehouse.getId(), product.getId(), "20");
        Vehicle vehicle = persistVehicle(warehouse.getId());

        // Yuklenen 10, satilan+iade 7 -> 3 birim aciklanamayan eksik (stoktan dusulur).
        vehicleReconciliationService.reconcile(COMPANY, vehicle.getId(), product.getId(), LocalDate.now(),
                new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("2"), 1L);

        assertThat(genelLocBalance(warehouse.getId(), product.getId())).isEqualByComparingTo("17");
    }

    @Test
    void vehicleReconciliation_surplus_onLocationRequiredWarehouse_syncsGenelLocation() {
        Product product = persistProduct("20");
        Warehouse warehouse = persistLocationWarehouse();
        seedGenelLocation(warehouse.getId(), product.getId(), "20");
        Vehicle vehicle = persistVehicle(warehouse.getId());

        // Yuklenen 10, satilan+iade 12 -> 2 birim fazla aciklanan (stoğa eklenir; NONE takipli
        // ürün olduğundan lot/seri engeline takılmaz).
        vehicleReconciliationService.reconcile(COMPANY, vehicle.getId(), product.getId(), LocalDate.now(),
                new BigDecimal("10"), new BigDecimal("8"), new BigDecimal("4"), 1L);

        assertThat(genelLocBalance(warehouse.getId(), product.getId())).isEqualByComparingTo("22");
    }

    private Product persistProduct(String stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M201-" + (seq++));
        p.setProductName("M201 Test Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal(stock));
        p.setPurchasePrice(new BigDecimal("10"));
        return productRepository.save(p);
    }

    private Warehouse persistLocationWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M201 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsLocationRequired(true);
        return warehouseRepository.save(w);
    }

    private Vehicle persistVehicle(Long warehouseId) {
        Vehicle v = new Vehicle();
        v.setCompanyId(COMPANY);
        v.setPlateNumber("M201-" + (seq++));
        v.setWarehouseId(warehouseId);
        v.setIsActive(true);
        return vehicleRepository.save(v);
    }
}
