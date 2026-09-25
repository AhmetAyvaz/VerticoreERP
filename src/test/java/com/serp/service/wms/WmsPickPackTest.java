package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.domain.wms.WmsOutboundStatus;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.WarehouseLocationService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** DENETIM D1: toplama → paketleme → sevk, eksik toplama politikası, kapasite politikası, dalga. */
@SpringBootTest
@Transactional
class WmsPickPackTest {

    private static final Long COMPANY = 1L;

    @Autowired WmsOutboundService outboundService;
    @Autowired WmsPickingService pickingService;
    @Autowired WarehouseLocationService locationService;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseLocationRepository locationRepository;
    @Autowired ProductRepository productRepository;
    @Autowired SystemParameterRepository parameterRepository;

    private long seq = System.nanoTime() % 100000;
    private Warehouse warehouse;
    private Product product;
    private WarehouseLocation shelf;
    private WarehouseLocation staging;

    private void param(String key, String value) {
        var row = parameterRepository.findByCompanyIdAndParamKey(COMPANY, key).orElseThrow();
        row.setParamValue(value);
        parameterRepository.saveAndFlush(row);
    }

    private WarehouseLocation location(String code, boolean pickable) {
        WarehouseLocation l = new WarehouseLocation();
        l.setCompanyId(COMPANY);
        l.setWarehouseId(warehouse.getId());
        l.setCode(code);
        l.setLocationType("BIN");
        l.setIsPickable(pickable);
        return locationRepository.save(l);
    }

    @BeforeEach
    void setUp() {
        warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("D1 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse.setIsLocationRequired(true);
        warehouse = warehouseRepository.save(warehouse);
        product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("D1-" + (seq++));
        product.setProductName("D1 Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(new BigDecimal("100"));
        product = productRepository.save(product);
        shelf = location("A-01-" + seq, true);
        staging = location("STAGING-OUT", false);
        locationService.adjustBalance(COMPANY, shelf.getId(), product.getId(), new BigDecimal("10"));
    }

    private WmsOutboundHeader draft(String qty) {
        WmsOutboundHeader h = new WmsOutboundHeader();
        h.setWarehouseId(warehouse.getId());
        WmsOutboundItem it = new WmsOutboundItem();
        it.setProductId(product.getId());
        it.setExpectedQty(new BigDecimal(qty));
        return outboundService.create(COMPANY, 1L, h, List.of(it), null, null);
    }

    @Test
    void pickRequired_blocksDirectDispatch_thenPickPackDispatchMovesStockFromShelf() {
        param("WMS_PICK_REQUIRED", "true");
        param("WMS_PACK_REQUIRED", "true");
        WmsOutboundHeader h = draft("4");
        assertThatThrownBy(() -> outboundService.dispatch(COMPANY, h.getId(), null, "34 ABC 123"))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("toplama");

        pickingService.startPicking(COMPANY, h.getId());
        var lines = pickingService.pickLines(COMPANY, h.getId());
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getLocationId()).isEqualTo(shelf.getId());
        pickingService.confirmPick(COMPANY, lines.get(0).getId(), new BigDecimal("4"));
        assertThat(locationService.balanceOf(COMPANY, shelf.getId(), product.getId())).isEqualByComparingTo("6");
        assertThat(locationService.balanceOf(COMPANY, staging.getId(), product.getId())).isEqualByComparingTo("4");
        pickingService.completePicking(COMPANY, h.getId());

        assertThatThrownBy(() -> outboundService.dispatch(COMPANY, h.getId(), null, null))
                .hasMessageContaining("paketleme");
        Long itemId = outboundService.get(COMPANY, h.getId()).getItems().get(0).getId();
        assertThatThrownBy(() -> pickingService.addPackage(COMPANY, h.getId(), null, null, Map.of(itemId, new BigDecimal("5"))))
                .hasMessageContaining("aşamaz");
        pickingService.addPackage(COMPANY, h.getId(), new BigDecimal("2.5"), null, Map.of(itemId, new BigDecimal("4")));
        pickingService.completePacking(COMPANY, h.getId());

        WmsOutboundHeader shipped = outboundService.dispatch(COMPANY, h.getId(), null, "34 ABC 123");
        assertThat(shipped.getStatus()).isEqualTo(WmsOutboundStatus.DISPATCHED);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("96");
        assertThat(locationService.balanceOf(COMPANY, staging.getId(), product.getId())).isEqualByComparingTo("0");
    }

    @Test
    void shortPick_blockedByDefault_partialShipsOnlyPickedQty() {
        param("WMS_PICK_REQUIRED", "true");
        WmsOutboundHeader h = draft("15"); // rafta yalnız 10 var
        pickingService.startPicking(COMPANY, h.getId());
        var line = pickingService.pickLines(COMPANY, h.getId()).get(0);
        assertThat(line.getQty()).isEqualByComparingTo("10"); // eksik kalan 5 için satır açılmadı
        pickingService.confirmPick(COMPANY, line.getId(), new BigDecimal("10"));
        assertThatThrownBy(() -> pickingService.completePicking(COMPANY, h.getId()))
                .hasMessageContaining("Eksik toplanan");

        param("WMS_SHORT_PICK_POLICY", "ALLOW_PARTIAL");
        pickingService.completePicking(COMPANY, h.getId());
        WmsOutboundHeader shipped = outboundService.dispatch(COMPANY, h.getId(), null, null);
        assertThat(shipped.getItems().get(0).getShippedQty()).isEqualByComparingTo("10");
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("90");
    }

    @Test
    void cancelWhilePicked_returnsGoodsToShelf() {
        param("WMS_PICK_REQUIRED", "true");
        WmsOutboundHeader h = draft("3");
        pickingService.startPicking(COMPANY, h.getId());
        pickingService.confirmPick(COMPANY, pickingService.pickLines(COMPANY, h.getId()).get(0).getId(), new BigDecimal("3"));
        outboundService.cancel(COMPANY, h.getId());
        assertThat(locationService.balanceOf(COMPANY, shelf.getId(), product.getId())).isEqualByComparingTo("10");
        assertThat(locationService.balanceOf(COMPANY, staging.getId(), product.getId())).isEqualByComparingTo("0");
    }

    @Test
    void capacityPolicy_blockRejects_offAndWarnAllow() {
        shelf.setMaxCapacityQty(new BigDecimal("12"));
        locationRepository.saveAndFlush(shelf);
        param("WMS_CAPACITY_POLICY", "BLOCK");
        assertThatThrownBy(() -> locationService.assertCapacity(COMPANY, shelf.getId(), new BigDecimal("5")))
                .hasMessageContaining("kapasitesi aşılıyor");
        locationService.assertCapacity(COMPANY, shelf.getId(), new BigDecimal("2")); // 12/12: sınırda serbest
        param("WMS_CAPACITY_POLICY", "WARN_AND_ALLOW");
        locationService.assertCapacity(COMPANY, shelf.getId(), new BigDecimal("5")); // uyarır ama izin verir
        param("WMS_CAPACITY_POLICY", "OFF");
        locationService.assertCapacity(COMPANY, shelf.getId(), new BigDecimal("50"));
    }

    @Test
    void wave_startsPickingForAllAndAggregatesTasksByLocation() {
        WmsOutboundHeader a = draft("2");
        WmsOutboundHeader b = draft("3");
        var wave = pickingService.createWave(COMPANY, 1L, List.of(a.getId(), b.getId()));
        assertThat(outboundService.get(COMPANY, a.getId()).getStatus()).isEqualTo(WmsOutboundStatus.PICKING);
        var tasks = pickingService.waveTasks(COMPANY, wave.getId());
        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).qty()).isEqualByComparingTo("5");
        assertThat(tasks.get(0).locationId()).isEqualTo(shelf.getId());
    }
}
