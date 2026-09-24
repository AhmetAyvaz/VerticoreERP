package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 171 - canlı bulgu (bug-hunting fork'u): "Lokasyon Takibi Gerekli mi?" açık
 * ama Mal Kabul/Sevkiyat zemini KAPALI bir depoda, normal (staged olmayan) belge akışları
 * ({@link StockVoucherService}, {@link DeliveryNoteService}, {@link SalesInvoiceService}, {@link
 * PurchaseInvoiceService}) hiçbir zaman bir lokasyon seçmediğinden {@code stock_by_location} hiç
 * güncellenmiyordu - {@code current_stock} doğruydu ama lokasyon raporları hep boş/%0 görünüyordu.
 * {@link WarehouseLocationService#adjustBalanceIfLocationRequired} artık bu boşluğu, WMS'in
 * STAGING-IN/STAGING-OUT sentetik lokasyon deseniyle AYNI mantıkla ("GENEL" sentetik lokasyon)
 * kapatıyor.
 */
@SpringBootTest
@Transactional
class WarehouseLocationBalanceSyncTest {

    private static final Long COMPANY = 1L;

    @Autowired WarehouseLocationService warehouseLocationService;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockByLocationRepository stockByLocationRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void adjustBalanceIfLocationRequired_isNoOpOnNormalWarehouse() {
        Warehouse w = persistWarehouse(false);
        Product p = persistProduct();

        warehouseLocationService.adjustBalanceIfLocationRequired(COMPANY, w.getId(), p.getId(), new BigDecimal("10"));

        assertThat(stockByLocationRepository.findAll()).noneMatch(s -> p.getId().equals(s.getProductId()));
    }

    @Test
    void adjustBalanceIfLocationRequired_onLocationTrackedWarehouse_createsGenelBucket() {
        Warehouse w = persistWarehouse(true);
        Product p = persistProduct();

        warehouseLocationService.adjustBalanceIfLocationRequired(COMPANY, w.getId(), p.getId(), new BigDecimal("10"));
        warehouseLocationService.adjustBalanceIfLocationRequired(COMPANY, w.getId(), p.getId(), new BigDecimal("-3"));

        List<StockByLocation> rows = stockByLocationRepository.findAll().stream()
                .filter(s -> p.getId().equals(s.getProductId())).toList();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getQuantity()).isEqualByComparingTo("7");
    }

    /** bkz. sınıf yorumu - uçtan uca: OPENING (IN) fişiyle giriş, SCRAP (OUT) fişiyle çıkış -
     * stock_by_location toplamı her adımda current_stock ile eşleşmeli. */
    @Test
    void stockVoucher_onLocationTrackedNormalWarehouse_keepsLocationBalanceInSyncWithCurrentStock() {
        Warehouse w = persistWarehouse(true);
        Product p = persistProduct();

        StockVoucher opening = new StockVoucher();
        opening.setVoucherType(StockVoucherType.OPENING);
        opening.setDirection("IN");
        opening.setWarehouseId(w.getId());
        opening.setVoucherDate(LocalDate.now());
        StockVoucherItem openingItem = new StockVoucherItem();
        openingItem.setProductId(p.getId());
        openingItem.setQuantity(new BigDecimal("20"));
        StockVoucher savedOpening = stockVoucherService.create(COMPANY, 1L, opening, List.of(openingItem));
        stockVoucherService.approve(COMPANY, savedOpening.getId(), 1L);

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("20");
        assertThat(sumLocationQty(p.getId())).isEqualByComparingTo("20");

        StockVoucher scrap = new StockVoucher();
        scrap.setVoucherType(StockVoucherType.SCRAP);
        scrap.setDirection("OUT");
        scrap.setWarehouseId(w.getId());
        scrap.setVoucherDate(LocalDate.now());
        StockVoucherItem scrapItem = new StockVoucherItem();
        scrapItem.setProductId(p.getId());
        scrapItem.setQuantity(new BigDecimal("6"));
        StockVoucher savedScrap = stockVoucherService.create(COMPANY, 1L, scrap, List.of(scrapItem));
        stockVoucherService.approve(COMPANY, savedScrap.getId(), 1L);

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("14");
        assertThat(sumLocationQty(p.getId())).isEqualByComparingTo("14");

        // bkz. sınıf yorumu - iptalde de simetrik: SCRAP iptal edilince lokasyon bakiyesi geri gelir.
        stockVoucherService.cancel(COMPANY, savedScrap.getId(), 1L);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("20");
        assertThat(sumLocationQty(p.getId())).isEqualByComparingTo("20");
    }

    private BigDecimal sumLocationQty(Long productId) {
        return stockByLocationRepository.findAll().stream()
                .filter(s -> productId.equals(s.getProductId()))
                .map(StockByLocation::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("LOCSYNC-" + (seq++));
        product.setProductName("Test Ürün LOCSYNC");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse(boolean locationRequired) {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("LOCSYNC Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse.setIsLocationRequired(locationRequired);
        return warehouseRepository.save(warehouse);
    }
}
