package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 169 - canlı bulgu: madde 168'in staging düzeltmesini canlı doğrularken
 * ortaya çıktı - {@link StockVoucherService}, staged/normal fark etmeksizin {@link
 * StockLotService}'i HİÇ çağırmıyordu. Normal (WMS gate'i olmayan) bir depoda lot/SKT takipli bir
 * ürün Stok Fişi ile girip çıktığında `stock_lots` hiç güncellenmiyordu - fişin kendi `lot_no`/
 * `expiry_date` alanı doluydu ama bu bilgi hiçbir zaman gerçek lot defterine yansımıyordu (FEFO/
 * SKT-blokajı/lot raporlaması bu stoğu hiç görmüyordu).
 */
@SpringBootTest
@Transactional
class StockVoucherLotTrackingTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void openingVoucherIn_onNormalWarehouse_lotTrackedProduct_populatesStockLots() {
        Product p = persistProduct("LOT_EXPIRY");
        Warehouse w = persistWarehouse();

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setLotNo("SVLOT-001");
        item.setExpiryDate(LocalDate.now().plusMonths(3));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));

        // BUG fixed: eskiden bu onaydan sonra stock_lots BOŞ kalıyordu (stok yine de 10'a çıkıyordu -
        // stockMovementService.recordIn/currentStock etkilenmiyordu, yalnızca lot defteri kayıyordu).
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        List<StockLot> lots = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId());
        assertThat(lots).hasSize(1);
        assertThat(lots.get(0).getLotNo()).isEqualTo("SVLOT-001");
        assertThat(lots.get(0).getQtyOnHand()).isEqualByComparingTo("10");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
    }

    @Test
    void scrapVoucher_onNormalWarehouse_lotTrackedProduct_consumesFromStockLots() {
        Product p = persistProduct("LOT");
        Warehouse w = persistWarehouse();

        StockLot existing = new StockLot();
        existing.setCompanyId(COMPANY);
        existing.setProductId(p.getId());
        existing.setWarehouseId(w.getId());
        existing.setLotNo("SVLOT-SCRAP-1");
        existing.setQtyOnHand(new BigDecimal("12"));
        existing.setStatus("ACTIVE");
        stockLotRepository.save(existing);
        p.setCurrentStock(new BigDecimal("12"));
        productRepository.save(p);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));

        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        StockLot lot = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId()).get(0);
        assertThat(lot.getQtyOnHand()).isEqualByComparingTo("7");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("7");
    }

    private Product persistProduct(String trackingType) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("SVLOT-" + (seq++));
        product.setProductName("Test Ürün SVLOT");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("SVLOT Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
