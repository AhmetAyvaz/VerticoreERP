package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductUnit;
import com.serp.repository.ProductRepository;
import com.serp.repository.ProductUnitRepository;
import com.serp.service.pricing.UnitConversionException;
import com.serp.service.pricing.UnitConversionService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - çok seviyeli birim dönüşümü
 * (ADET → KOLİ ×12 → PALET ×480).
 */
@SpringBootTest
@Transactional
class Madde133UnitEngineTest {

    private static final Long COMPANY = 1L;

    @Autowired UnitConversionService unitConversionService;
    @Autowired ProductRepository productRepository;
    @Autowired ProductUnitRepository productUnitRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void engine_resolvesMultiLevelBaseMultiplier() {
        Product p = new Product();
        p.setUnit("ADET");
        p.setStockCode("M133-" + (seq++));

        ProductUnit koli = new ProductUnit();
        koli.setUnitCode("KOLI");
        koli.setBaseMultiplier(new BigDecimal("12"));
        ProductUnit palet = new ProductUnit();
        palet.setUnitCode("PALET");
        palet.setBaseMultiplier(new BigDecimal("480"));
        List<ProductUnit> units = List.of(koli, palet);

        assertThat(unitConversionService.baseMultiplierOf(p, units, "ADET")).isEqualByComparingTo("1");
        assertThat(unitConversionService.baseMultiplierOf(p, units, "KOLI")).isEqualByComparingTo("12");
        assertThat(unitConversionService.baseMultiplierOf(p, units, "PALET")).isEqualByComparingTo("480");
        assertThat(unitConversionService.toBaseQuantity(p, units, new BigDecimal("3"), "PALET")).isEqualByComparingTo("1440");

        assertThatThrownBy(() -> unitConversionService.baseMultiplierOf(p, units, "TON"))
                .isInstanceOf(UnitConversionException.class);
    }

    @Test
    void productUnits_persistAndReadBack() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M133-P-" + (seq++));
        p.setProductName("Birim Test");
        p.setUnit("KG");
        p.setCurrentStock(BigDecimal.ZERO);
        Long pid = productRepository.save(p).getId();

        for (String[] u : new String[][] {{"KG", "1"}, {"CUVAL", "25"}, {"TON", "1000"}}) {
            ProductUnit pu = new ProductUnit();
            pu.setCompanyId(COMPANY);
            pu.setProductId(pid);
            pu.setUnitCode(u[0]);
            pu.setBaseMultiplier(new BigDecimal(u[1]));
            productUnitRepository.save(pu);
        }

        List<ProductUnit> back = productUnitRepository.findByCompanyIdAndProductIdOrderBySortOrderAscUnitCodeAsc(COMPANY, pid);
        assertThat(back).hasSize(3);
        assertThat(unitConversionService.toBaseQuantity(p, back, new BigDecimal("2"), "CUVAL")).isEqualByComparingTo("50");
    }

    @Test
    void migration_seededExistingProductsBaseUnit() {
        // V106 mevcut ürünlerin ana birimini product_units'e taşıdı.
        List<ProductUnit> all = productUnitRepository.findByCompanyIdOrderBySortOrderAscUnitCodeAsc(COMPANY);
        assertThat(all).isNotEmpty();
        assertThat(all).anyMatch(u -> u.getBaseMultiplier().compareTo(BigDecimal.ONE) == 0 && Boolean.TRUE.equals(u.getIsStockUnit()));
    }
}
