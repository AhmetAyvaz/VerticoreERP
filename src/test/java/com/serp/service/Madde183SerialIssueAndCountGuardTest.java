package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 183 - canlı bulgu (bug-hunting fork'u, 13. tur): (1) {@link
 * StockLotService#issue} seri no takipli üründe kullanıcının seçtiği seri no'yu yok sayıp FEFO
 * ile rastgele bir birim düşürüyordu; (2) pasif bir ürünün Sayım farkı, madde 181'in korumasıyla
 * kalıcı olarak (tüm sayım oturumu için) bloke oluyordu.
 */
@SpringBootTest
@Transactional
class Madde183SerialIssueAndCountGuardTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired StockLotService stockLotService;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void issue_withExplicitSerialNo_consumesExactlyThatSerial_notFefoOldest() {
        Product p = serialProduct();
        stockLotService.receive(COMPANY, p, 1L, BigDecimal.ONE, null, "SN-OLD", null, null, null);
        stockLotService.receive(COMPANY, p, 1L, BigDecimal.ONE, null, "SN-NEW", null, null, null);

        List<StockLotService.Consumption> consumed =
                stockLotService.issue(COMPANY, p, 1L, BigDecimal.ONE, null, "SN-NEW");

        assertThat(consumed).hasSize(1);
        assertThat(consumed.get(0).serialNo()).isEqualTo("SN-NEW");

        StockLot oldLot = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId())
                .stream().filter(l -> "SN-OLD".equals(l.getSerialNo())).findFirst().orElseThrow();
        assertThat(oldLot.getQtyOnHand()).isEqualByComparingTo("1"); // dokunulmadı
    }

    @Test
    void issue_serialTracked_withoutExplicitSerialNo_isRejected_noSilentFefoFallback() {
        Product p = serialProduct();
        stockLotService.receive(COMPANY, p, 1L, BigDecimal.ONE, null, "SN-ONLY", null, null, null);

        assertThatThrownBy(() -> stockLotService.issue(COMPANY, p, 1L, BigDecimal.ONE, null, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Seri No seçilmeli");
    }

    @Test
    void issue_serialTracked_unknownSerial_isRejected() {
        Product p = serialProduct();
        stockLotService.receive(COMPANY, p, 1L, BigDecimal.ONE, null, "SN-REAL", null, null, null);

        assertThatThrownBy(() -> stockLotService.issue(COMPANY, p, 1L, BigDecimal.ONE, null, "SN-DOES-NOT-EXIST"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("stokta bulunamadı");
    }

    @Test
    void countDiffVoucher_forInactiveProduct_isNotBlockedByActiveProductGuard() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M183-CNT-" + (seq++));
        p.setProductName("Sayim Pasif Urun");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.TEN);
        p.setIsActive(false);
        p = productRepository.save(p);
        Warehouse w = warehouse();

        var deficits = List.of(new StockVoucherService.CountDiffLine(p.getId(), new BigDecimal("3"), null));
        var result = stockVoucherService.createFromCountDiffs(
                COMPANY, USER, 999L, w.getId(), "SAYIM-M183", deficits, List.of());

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getItems()).hasSize(1);
    }

    private Product serialProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M183-SN-" + (seq++));
        p.setProductName("Seri Takipli Urun");
        p.setUnit("ADET");
        p.setTrackingType("SERIAL");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M183 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
