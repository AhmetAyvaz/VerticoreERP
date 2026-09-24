package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.StockTransfer;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.StockTransferDto;
import com.serp.web.dto.StockTransferItemDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 190 - canlı bulgu (bug-hunting fork'u, 20. tur): {@code
 * StockTransferService} (deprecated "Depo Transfer Fişi" - StockVoucher'ın TRANSFER tipinden
 * AYRI, paralel bir özellik, geriye dönük uyumluluk için korunuyor) lot takipli üründe
 * `stock_lots`'a hiç dokunmuyordu - ne {@code create()} ne {@code cancel()} - company-wide toplam
 * ve stok hareketleri doğru olsa da depo-bazlı parti kırılımı hem transfer ANINDA hem iptalde
 * kalıcı olarak yanlış kalıyordu.
 */
@SpringBootTest
@Transactional
class Madde190StockTransferLotTest {

    private static final Long COMPANY = 1L;

    @Autowired StockTransferService stockTransferService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void transferringLotProduct_movesLotToTargetWarehouse_andCancelMovesItBack() {
        Product p = persistProduct();
        Warehouse source = persistWarehouse();
        Warehouse target = persistWarehouse();

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(p.getId());
        lot.setWarehouseId(source.getId());
        lot.setLotNo("M190-LOT1");
        lot.setQtyOnHand(new BigDecimal("10"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        p.setCurrentStock(new BigDecimal("10"));
        productRepository.save(p);

        StockTransferDto request = new StockTransferDto();
        request.setSourceWarehouseId(source.getId());
        request.setTargetWarehouseId(target.getId());
        StockTransferItemDto item = new StockTransferItemDto();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("4"));
        request.setItems(List.of(item));

        StockTransfer saved = stockTransferService.create(COMPANY, 1L, request);

        // BUG fixed: transfer ANINDA lot iki depo arasında bölünmeli.
        assertThat(lotQty(p.getId(), source.getId(), "M190-LOT1")).isEqualByComparingTo("6");
        assertThat(lotQty(p.getId(), target.getId(), "M190-LOT1")).isEqualByComparingTo("4");

        stockTransferService.cancel(COMPANY, saved.getId());

        // BUG fixed: iptalde lot tamamen kaynak depoya geri dönmeli.
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(p.getId(), source.getId(), "M190-LOT1")).isEqualByComparingTo("10");
        assertThat(lotQty(p.getId(), target.getId(), "M190-LOT1")).isEqualByComparingTo("0");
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
        product.setStockCode("M190-" + (seq++));
        product.setProductName("M190 Lot Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType("LOT");
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M190 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
