package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** DENETIM D2: hareketli ortalama maliyet — alış iadesi ortalamadan çıkar, satış iadesi girişi, negatif stok sonrası giriş. */
@SpringBootTest
@Transactional
class StockValuationMovingAverageTest {

    private static final Long COMPANY = 1L;

    @Autowired StockMovementService movements;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SystemParameterRepository parameterRepository;

    private Product product;
    private Warehouse warehouse;
    private long seq = System.nanoTime() % 100000;

    @BeforeEach
    void setUp() {
        parameterRepository.findByCompanyIdAndParamKey(COMPANY, "INV_VALUATION_METHOD").ifPresent(p -> {
            p.setParamValue("MOVING_AVERAGE");
            parameterRepository.saveAndFlush(p);
        });
        warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("D2 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);
        product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("D2-" + (seq++));
        product.setProductName("D2 Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product = productRepository.save(product);
    }

    private StockMovement in(String qty, String cost) {
        return movements.recordIn(COMPANY, product.getId(), warehouse.getId(), StockMovementType.FATURA_GIRIS, 1L, new BigDecimal(qty), new BigDecimal(cost));
    }

    private BigDecimal avg() {
        return productRepository.findById(product.getId()).orElseThrow().getMovingAvgCost();
    }

    @Test
    void purchaseReturnLeavesAtAverageCost_notReturnPrice_andKeepsAverage() {
        in("10", "100");
        in("10", "200");
        assertThat(avg()).isEqualByComparingTo("150");
        // alış iadesi: çağıran iade fiyatını (200) verse de çıkış ortalama maliyetle (150) yapılır, ortalama değişmez
        StockMovement out = movements.recordOut(COMPANY, product.getId(), warehouse.getId(), StockMovementType.IADE_CIKIS, 2L, new BigDecimal("4"), new BigDecimal("200"));
        assertThat(out.getUnitCost()).isEqualByComparingTo("150");
        assertThat(avg()).isEqualByComparingTo("150");
    }

    @Test
    void salesReturnEntryAtOriginalCostKeepsAverageWeighted() {
        in("10", "100");
        movements.recordOut(COMPANY, product.getId(), warehouse.getId(), StockMovementType.FATURA_CIKIS, 3L, new BigDecimal("5"), new BigDecimal("999"));
        // 5 adet 100 TL maliyetle iade girer → ortalama 100 kalır
        movements.recordIn(COMPANY, product.getId(), warehouse.getId(), StockMovementType.IADE_GIRIS, 4L, new BigDecimal("5"), new BigDecimal("100"));
        assertThat(avg()).isEqualByComparingTo("100");
    }

    @Test
    void entryAfterNegativeStock_doesNotProduceNegativeOrZeroAverage() {
        in("2", "100");
        movements.recordOut(COMPANY, product.getId(), warehouse.getId(), StockMovementType.FATURA_CIKIS, 5L, new BigDecimal("5"), new BigDecimal("100")); // stok -3
        in("10", "120");
        assertThat(avg()).isPositive();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("7");
    }
}
