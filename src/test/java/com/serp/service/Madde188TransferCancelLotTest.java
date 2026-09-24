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
 * bkz. PROGRESS madde 188 - canlı bulgu (bug-hunting fork'u, 18. tur): {@code
 * StockVoucherService#cancel}'in TRANSFER dalı, onay anında (applyOut/applyIn) lotu kaynak
 * depodan hedef depoya taşıyan {@code StockLotService} çağrılarının simetriğini hiç yapmıyordu -
 * genel toplam (company-wide) doğru kalsa da depo-bazlı `stock_lots` kırılımı iptalden sonra
 * kalıcı olarak yanlış kalıyordu (hedef depoda hayalet bakiye, kaynak depoda eksik bakiye).
 */
@SpringBootTest
@Transactional
class Madde188TransferCancelLotTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void cancellingLotTransfer_movesLotBackToSourceWarehouse() {
        Product p = persistProduct();
        Warehouse source = persistWarehouse();
        Warehouse target = persistWarehouse();

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(p.getId());
        lot.setWarehouseId(source.getId());
        lot.setLotNo("M188-LOT1");
        lot.setQtyOnHand(new BigDecimal("10"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        p.setCurrentStock(new BigDecimal("10"));
        productRepository.save(p);

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.TRANSFER);
        draft.setSourceWarehouseId(source.getId());
        draft.setTargetWarehouseId(target.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("4"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        assertThat(lotQty(p.getId(), source.getId(), "M188-LOT1")).isEqualByComparingTo("6");
        assertThat(lotQty(p.getId(), target.getId(), "M188-LOT1")).isEqualByComparingTo("4");

        stockVoucherService.cancel(COMPANY, saved.getId(), 1L);

        // BUG fixed: lot tamamen kaynak depoya geri dönmeli, hedef depoda hiç kalmamalı.
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(p.getId(), source.getId(), "M188-LOT1")).isEqualByComparingTo("10");
        assertThat(lotQty(p.getId(), target.getId(), "M188-LOT1")).isEqualByComparingTo("0");
    }

    private BigDecimal lotQty(Long productId, Long warehouseId, String lotNo) {
        return stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, productId).stream()
                .filter(l -> warehouseId.equals(l.getWarehouseId()) && lotNo.equals(l.getLotNo()))
                .findFirst()
                .map(StockLot::getQtyOnHand)
                .orElse(BigDecimal.ZERO);
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M188-" + (seq++));
        product.setProductName("M188 Lot Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType("LOT");
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M188 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
