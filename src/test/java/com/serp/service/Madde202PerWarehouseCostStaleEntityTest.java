package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WarehouseStockRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 202 - canlı bulgu (bug-hunting fork'u, 30. tur): {@code
 * INV_COST_PER_WAREHOUSE=true} iken, AYNI transaction içinde AYNI ürün+depo için birden fazla
 * mal girişi (ör. aynı ürünün iki kalemi tek faturada) olduğunda {@code StockCostService
 * #recordInbound}'un eski {@code find()}+entity+{@code save()} kalıbı, Hibernate'in
 * persistence-context'inde (identity map) kalan BAYAT bir entity'yi geri yazarak {@code
 * WarehouseStockRepository#applyQuantityDelta}'nın (native SQL, {@link StockMovementService}
 * tarafından hemen önce çağrılır) artırdığı {@code warehouse_stock.quantity}'yi SİLİYORDU -
 * ikinci (ve sonraki) girişlerin miktarı depo-bazlı bakiyeden kalıcı olarak kayboluyordu (şirket
 * geneli {@code products.current_stock} doğru kalırken).
 */
@SpringBootTest
@Transactional
class Madde202PerWarehouseCostStaleEntityTest {

    private static final Long COMPANY = 1L;

    @Autowired StockMovementService stockMovementService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseStockRepository warehouseStockRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    private void setParam(String key, String v) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresent(sp -> {
            sp.setParamValue(v);
            systemParameterRepository.save(sp);
        });
    }

    @Test
    void twoInboundMovements_sameProductWarehouse_sameTransaction_preservesFullQuantity() {
        setParam("INV_VALUATION_METHOD", "WEIGHTED_AVERAGE");
        setParam("INV_COST_PER_WAREHOUSE", "true");
        try {
            Product product = persistProduct();
            Warehouse warehouse = persistWarehouse();

            // Fork'un canlı kanıtladığı TAM senaryo: aynı transaction içinde (bu test metodu
            // @Transactional) aynı ürün+depo için İKİ ayrı mal girişi - ör. aynı ürünün iki
            // kalemi tek faturada.
            stockMovementService.recordIn(COMPANY, product.getId(), warehouse.getId(),
                    StockMovementType.ACILIS, 1L, new BigDecimal("10"), new BigDecimal("100"));
            stockMovementService.recordIn(COMPANY, product.getId(), warehouse.getId(),
                    StockMovementType.ACILIS, 1L, new BigDecimal("20"), new BigDecimal("200"));

            var ws = warehouseStockRepository.findByCompanyIdAndProductIdAndWarehouseId(
                    COMPANY, product.getId(), warehouse.getId()).orElseThrow();

            // BUG fixed: eskiden burada 10.000 kalırdı (ikinci girişin 20 birimi SİLİNİRDİ).
            assertThat(ws.getQuantity()).isEqualByComparingTo("30");
            // (10*100 + 20*200) / 30 = 166.6667
            assertThat(ws.getMovingAvgCost()).isEqualByComparingTo("166.6667");
            assertThat(ws.getLastCost()).isEqualByComparingTo("200");

            assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                    .isEqualByComparingTo("30");
        } finally {
            setParam("INV_COST_PER_WAREHOUSE", "false");
        }
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M202-" + (seq++));
        p.setProductName("M202 Test Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M202 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
