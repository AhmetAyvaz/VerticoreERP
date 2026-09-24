package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StockLotService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 182 - canlı bulgu (bug-hunting fork'u, 12. tur): (1) WMS Mal Kabul/Sevkiyat
 * madde 181'in pasif ürün kontrolünden tamamen habersizdi; (2) {@link StockLotService#receive}
 * seri no takipli üründe aynı seri no'ya birden fazla mal kabulüne (qtyOnHand&gt;1) izin
 * veriyordu.
 */
@SpringBootTest
@Transactional
class Madde182WmsAndSerialGuardTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired WmsInboundService wmsInboundService;
    @Autowired WmsOutboundService wmsOutboundService;
    @Autowired StockLotService stockLotService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void wmsInbound_withInactiveProduct_isRejected() {
        Product p = persistProduct(false, "NONE");
        Warehouse w = warehouse();

        WmsInboundHeader h = new WmsInboundHeader();
        h.setWarehouseId(w.getId());
        WmsInboundItem it = new WmsInboundItem();
        it.setProductId(p.getId());
        it.setExpectedQty(new BigDecimal("5"));

        assertThatThrownBy(() -> wmsInboundService.create(COMPANY, USER, h, List.of(it), null, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Pasif ürün");
    }

    @Test
    void wmsOutbound_withInactiveProduct_isRejected() {
        Product p = persistProduct(false, "NONE");
        Warehouse w = warehouse();

        WmsOutboundHeader h = new WmsOutboundHeader();
        h.setWarehouseId(w.getId());
        WmsOutboundItem it = new WmsOutboundItem();
        it.setProductId(p.getId());
        it.setExpectedQty(new BigDecimal("5"));

        assertThatThrownBy(() -> wmsOutboundService.create(COMPANY, USER, h, List.of(it), null, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Pasif ürün");
    }

    @Test
    void serialReceive_duplicateActiveSerial_isRejected() {
        Product p = persistProduct(true, "SERIAL");
        Warehouse w = warehouse();
        String serial = "SN-" + (seq++);

        StockLot first = stockLotService.receive(
                COMPANY, p, w.getId(), BigDecimal.ONE, null, serial, null, null, null);
        assertThat(first.getQtyOnHand()).isEqualByComparingTo("1");

        assertThatThrownBy(() -> stockLotService.receive(
                        COMPANY, p, w.getId(), BigDecimal.ONE, null, serial, null, null, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("zaten stokta");
    }

    @Test
    void serialReceive_afterFullyConsumed_isAllowedAgain() {
        Product p = persistProduct(true, "SERIAL");
        Warehouse w = warehouse();
        String serial = "SN-" + (seq++);

        StockLot first = stockLotService.receive(
                COMPANY, p, w.getId(), BigDecimal.ONE, null, serial, null, null, null);
        first.setQtyOnHand(BigDecimal.ZERO);

        StockLot second = stockLotService.receive(
                COMPANY, p, w.getId(), BigDecimal.ONE, null, serial, null, null, null);
        assertThat(second.getQtyOnHand()).isEqualByComparingTo("1");
    }

    private Product persistProduct(boolean isActive, String trackingType) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M182-" + (seq++));
        product.setProductName("Test Ürün M182");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setIsActive(isActive);
        product.setTrackingType(trackingType);
        return productRepository.save(product);
    }

    private Warehouse warehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M182 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
