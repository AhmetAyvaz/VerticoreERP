package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.logistics.CarrierType;
import com.serp.domain.logistics.Driver;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.domain.wms.WmsOutboundStatus;
import com.serp.repository.DriverRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 141 FAZ 3 - WMS Sevkiyat: PENDING (stoksuz) → dispatch() (Şoför/Plaka +
 * stok düşüşü) → cancel() (ters kayıt). Şoför için mevcut Driver (drivers) FK kullanılır. */
@SpringBootTest
@Transactional
class Madde141WmsOutboundTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired WmsOutboundService service;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired DriverRepository driverRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product(String stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M141O-" + (seq++));
        p.setProductName("M141 Sevk Ürünü");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal(stock));
        p.setMovingAvgCost(new BigDecimal("10"));
        p.setPurchasePrice(new BigDecimal("10"));
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M141O Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setAllowNegativeStock("ALLOW");
        return warehouseRepository.save(w);
    }

    private Driver driver() {
        Driver d = new Driver();
        d.setCompanyId(COMPANY);
        d.setDriverFullName("M141 Şoför " + (seq++));
        d.setDriverNationalId("11111111110");
        d.setDefaultPlate("34 ABC " + seq);
        d.setCarrierType(CarrierType.SIRKET);
        d.setCarrierTitle("M141 Nakliyat");
        d.setCarrierTaxOrNationalId("1234567890");
        return driverRepository.save(d);
    }

    private WmsOutboundHeader draft(Long warehouseId, Long productId, String qty) {
        WmsOutboundHeader h = new WmsOutboundHeader();
        h.setWarehouseId(warehouseId);
        WmsOutboundItem it = new WmsOutboundItem();
        it.setProductId(productId);
        it.setExpectedQty(new BigDecimal(qty));
        return service.create(COMPANY, USER, h, List.of(it), null, null);
    }

    @Test
    void create_isDraftLike_noStockEffect() {
        Product p = product("100");
        Warehouse w = warehouse();
        WmsOutboundHeader h = draft(w.getId(), p.getId(), "10");
        assertThat(h.getOutboundNo()).matches("SVK-\\d{4}-\\d{6}");
        assertThat(h.getStatus()).isEqualTo(WmsOutboundStatus.PENDING);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("100");
    }

    @Test
    void dispatch_withDriver_appliesStockOut_defaultsPlateFromDriver() {
        Product p = product("100");
        Warehouse w = warehouse();
        Driver d = driver();
        WmsOutboundHeader h = draft(w.getId(), p.getId(), "30");

        WmsOutboundHeader dispatched = service.dispatch(COMPANY, h.getId(), d.getId(), null);

        assertThat(dispatched.getStatus()).isEqualTo(WmsOutboundStatus.DISPATCHED);
        assertThat(dispatched.getDriverId()).isEqualTo(d.getId());
        assertThat(dispatched.getVehiclePlate()).isEqualTo(d.getDefaultPlate());
        assertThat(dispatched.getDispatchedAt()).isNotNull();
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("70");
    }

    @Test
    void cancel_afterDispatch_reversesStock() {
        Product p = product("50");
        Warehouse w = warehouse();
        WmsOutboundHeader h = draft(w.getId(), p.getId(), "20");
        service.dispatch(COMPANY, h.getId(), null, "34 XYZ 99");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("30");

        WmsOutboundHeader cancelled = service.cancel(COMPANY, h.getId());
        assertThat(cancelled.getStatus()).isEqualTo(WmsOutboundStatus.CANCELLED);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("50");
    }
}
