package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StockVoucherService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 177 - canlı bulgu (bug-hunting fork'u): {@code ProductController
 * .softDelete()} eskiden yalnızca "hareket geçmişi var mı" bakıyordu - gerçek (sıfır olmayan)
 * stoğu veya açık konsinye bakiyesi olan bir ürün {@code force=true} ile tek tıkla silinebiliyor,
 * stoğu DB'de sonsuza kadar "hayalet" kalıyordu (yönetilemez, değerleme raporlarından sessizce
 * düşen). Bu artık şirket politikasından bağımsız, force ile bile aşılamayan koşulsuz bir engel.
 */
@SpringBootTest
@Transactional
class ProductDeleteStockGuardTest {

    private static final Long COMPANY = 1L;

    @Autowired ProductController productController;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired ConsignmentBalanceRepository consignmentBalanceRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void productWithRealStock_cannotBeDeletedEvenWithForce() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        openingIn(p, w, new BigDecimal("25"));
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("25");

        assertThatThrownBy(() -> productController.softDelete(p.getId(), true))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("stok var");

        // Ürün silinmemiş kalmalı, stok bozulmamalı.
        Product stillThere = productRepository.findById(p.getId()).orElseThrow();
        assertThat(stillThere.getIsDeleted()).isNotEqualTo(Boolean.TRUE);
        assertThat(stillThere.getCurrentStock()).isEqualByComparingTo("25");
    }

    @Test
    void productWithZeroStock_canStillBeDeleted() {
        Product p = persistProduct();
        var response = productController.softDelete(p.getId(), true);
        assertThat(response.getStatusCode().value()).isEqualTo(204);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getIsDeleted()).isEqualTo(Boolean.TRUE);
    }

    @Test
    void productWithOpenConsignmentBalance_cannotBeDeleted() {
        Product p = persistProduct();
        ConsignmentBalance b = new ConsignmentBalance();
        b.setCompanyId(COMPANY);
        b.setDirection("OUT");
        b.setPartyType("CUSTOMER");
        b.setPartyId(1L);
        b.setProductId(p.getId());
        b.setQtyOnHand(new BigDecimal("4"));
        consignmentBalanceRepository.save(b);

        assertThatThrownBy(() -> productController.softDelete(p.getId(), true))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("konsinye bakiyesi");
    }

    private void openingIn(Product p, Warehouse w, BigDecimal qty) {
        StockVoucher v = new StockVoucher();
        v.setVoucherType(StockVoucherType.OPENING);
        v.setDirection("IN");
        v.setWarehouseId(w.getId());
        v.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, v, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M177-" + (seq++));
        product.setProductName("Test Ürün M177");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M177 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
