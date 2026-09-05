package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.wms.WmsEntryType;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsInboundStatus;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 141 FAZ 2 - WMS Mal Kabul: PENDING (stoksuz) → complete() (stok + gerekirse
 * staging lokasyon bakiyesi) → cancel() (ters kayıt). MANUAL ve BARCODE giriş modları. */
@SpringBootTest
@Transactional
class Madde141WmsInboundTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired WmsInboundService service;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseLocationRepository warehouseLocationRepository;
    @Autowired StockByLocationRepository stockByLocationRepository;
    @Autowired com.serp.repository.ProductBarcodeRepository productBarcodeRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M141-" + (seq++));
        p.setProductName("M141 Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        p.setMovingAvgCost(new BigDecimal("10"));
        p.setPurchasePrice(new BigDecimal("10"));
        return productRepository.save(p);
    }

    private Warehouse warehouse(boolean locationRequired) {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M141 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setAllowNegativeStock("ALLOW");
        w.setIsLocationRequired(locationRequired);
        return warehouseRepository.save(w);
    }

    private WmsInboundHeader draft(Long warehouseId, Long productId, String expectedQty) {
        WmsInboundHeader h = new WmsInboundHeader();
        h.setWarehouseId(warehouseId);
        WmsInboundItem it = new WmsInboundItem();
        it.setProductId(productId);
        it.setExpectedQty(new BigDecimal(expectedQty));
        return service.create(COMPANY, USER, h, List.of(it), null, null);
    }

    @Test
    void create_isDraftLike_noStockEffect() {
        Product p = product();
        Warehouse w = warehouse(false);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "50");
        assertThat(h.getInboundNo()).matches("MKB-\\d{4}-\\d{6}");
        assertThat(h.getStatus()).isEqualTo(WmsInboundStatus.PENDING);
        assertThat(h.getEntryType()).isEqualTo(WmsEntryType.MANUAL);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("0");
    }

    @Test
    void manualEntry_setAcceptedQuantity_thenComplete_appliesStock_fullyMatched_completed() {
        Product p = product();
        Warehouse w = warehouse(false);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "50");
        Long itemId = h.getItems().get(0).getId();

        service.setAcceptedQuantity(COMPANY, h.getId(), itemId, new BigDecimal("50"));
        WmsInboundHeader completed = service.complete(COMPANY, h.getId());

        assertThat(completed.getStatus()).isEqualTo(WmsInboundStatus.COMPLETED);
        assertThat(completed.getCompletedAt()).isNotNull();
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("50");
    }

    @Test
    void partialAcceptance_completesAsPartial_locationRequiredWarehouse_stagesBalance() {
        Product p = product();
        Warehouse w = warehouse(true);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "50");
        Long itemId = h.getItems().get(0).getId();

        service.setAcceptedQuantity(COMPANY, h.getId(), itemId, new BigDecimal("30"));
        WmsInboundHeader completed = service.complete(COMPANY, h.getId());

        assertThat(completed.getStatus()).isEqualTo(WmsInboundStatus.PARTIAL);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("30");
        var stagingLoc = warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(COMPANY, w.getId(), "STAGING-IN")
                .orElseThrow();
        BigDecimal staged = stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, stagingLoc.getId(), p.getId())
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO);
        assertThat(staged).isEqualByComparingTo("30");
    }

    @Test
    void barcodeMode_scan_incrementsByOne_manualSetRejected() {
        Product p = product();
        var barcodeRepo = productBarcode(p.getId());
        Warehouse w = warehouse(false);
        w.setInboundEntryType(WmsEntryType.BARCODE);
        warehouseRepository.save(w);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "3");
        assertThat(h.getEntryType()).isEqualTo(WmsEntryType.BARCODE);
        Long itemId = h.getItems().get(0).getId();

        assertThrows(BusinessRuleViolationException.class,
                () -> service.setAcceptedQuantity(COMPANY, h.getId(), itemId, BigDecimal.TEN));

        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        WmsInboundHeader h2 = service.get(COMPANY, h.getId());
        assertThat(h2.getItems().get(0).getAcceptedQty()).isEqualByComparingTo("2");
    }

    @Test
    void cancel_afterComplete_reversesStock() {
        Product p = product();
        Warehouse w = warehouse(false);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "20");
        Long itemId = h.getItems().get(0).getId();
        service.setAcceptedQuantity(COMPANY, h.getId(), itemId, new BigDecimal("20"));
        service.complete(COMPANY, h.getId());
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("20");

        WmsInboundHeader cancelled = service.cancel(COMPANY, h.getId());
        assertThat(cancelled.getStatus()).isEqualTo(WmsInboundStatus.CANCELLED);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("0");
    }

    @Test
    void putaway_movesStagingBalanceToTargetLocation() {
        Product p = product();
        Warehouse w = warehouse(true);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "40");
        Long itemId = h.getItems().get(0).getId();
        service.setAcceptedQuantity(COMPANY, h.getId(), itemId, new BigDecimal("40"));
        service.complete(COMPANY, h.getId());

        var pending = service.pendingPutaway(COMPANY);
        assertThat(pending).anyMatch(it -> it.getId().equals(itemId));

        com.serp.domain.inventory.WarehouseLocation shelf = new com.serp.domain.inventory.WarehouseLocation();
        shelf.setCompanyId(COMPANY);
        shelf.setWarehouseId(w.getId());
        shelf.setCode("RAF-A-" + (seq++));
        shelf.setLocationType("BIN");
        shelf = warehouseLocationRepository.save(shelf);

        service.putaway(COMPANY, itemId, shelf.getId());

        var stagingLoc = warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(COMPANY, w.getId(), "STAGING-IN").orElseThrow();
        assertThat(stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, stagingLoc.getId(), p.getId())
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO)).isEqualByComparingTo("0");
        assertThat(stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, shelf.getId(), p.getId())
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO)).isEqualByComparingTo("40");
        assertThat(service.pendingPutaway(COMPANY)).noneMatch(it -> it.getId().equals(itemId));
    }

    @Test
    void complete_withoutAnyAcceptedQuantity_blocked() {
        Product p = product();
        Warehouse w = warehouse(false);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "20");
        assertThrows(BusinessRuleViolationException.class, () -> service.complete(COMPANY, h.getId()));
    }

    private String productBarcode(Long productId) {
        com.serp.domain.inventory.ProductBarcode pb = new com.serp.domain.inventory.ProductBarcode();
        pb.setCompanyId(COMPANY);
        pb.setProductId(productId);
        String code = "M141BC" + (seq++);
        pb.setBarcode(code);
        pb.setIsPrimary(true);
        productBarcodeRepository.save(pb);
        return code;
    }
}
