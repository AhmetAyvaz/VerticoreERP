package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockByLocationLotRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.WarehouseLocationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Lot takipli üründe toplama, raf lot kırılımından SKT'si en yakın lottan başlar; sevkte lotlar bazında düşer, iptalde geri gelir. */
@SpringBootTest
@Transactional
class WmsLotLocationPickTest {

    private static final Long COMPANY = 1L;

    @Autowired WmsOutboundService outboundService;
    @Autowired WmsPickingService pickingService;
    @Autowired WarehouseLocationService locationService;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseLocationRepository locationRepository;
    @Autowired ProductRepository productRepository;
    @Autowired StockLotRepository stockLotRepository;
    @Autowired StockByLocationLotRepository lotLocationRepository;
    @Autowired SystemParameterRepository parameterRepository;

    private long seq = System.nanoTime() % 100000;

    private WarehouseLocation location(Warehouse w, String code, boolean pickable) {
        WarehouseLocation l = new WarehouseLocation();
        l.setCompanyId(COMPANY);
        l.setWarehouseId(w.getId());
        l.setCode(code);
        l.setLocationType("BIN");
        l.setIsPickable(pickable);
        return locationRepository.save(l);
    }

    private void stockLot(Product p, Warehouse w, String lotNo, LocalDate expiry, String qty) {
        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(p.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo(lotNo);
        lot.setExpiryDate(expiry);
        lot.setQtyOnHand(new BigDecimal(qty));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
    }

    @Test
    void picksEarliestExpiryLotFirst_shipsPerLot_andCancelRestoresLots() {
        parameterRepository.findByCompanyIdAndParamKey(COMPANY, "WMS_PICK_REQUIRED").ifPresent(r -> {
            r.setParamValue("true");
            parameterRepository.saveAndFlush(r);
        });
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("LOT Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsLocationRequired(true);
        w = warehouseRepository.save(w);
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("LOTP-" + (seq++));
        p.setProductName("Lotlu Ürün");
        p.setUnit("ADET");
        p.setTrackingType("LOT_EXPIRY");
        p.setCurrentStock(new BigDecimal("15"));
        p = productRepository.save(p);
        WarehouseLocation shelfLate = location(w, "L-A-" + seq, true); // A rafı: SKT geç
        WarehouseLocation shelfEarly = location(w, "L-B-" + seq, true); // B rafı: SKT yakın
        WarehouseLocation staging = location(w, "STAGING-OUT", false);
        LocalDate early = LocalDate.now().plusDays(10);
        LocalDate late = LocalDate.now().plusDays(200);
        stockLot(p, w, "LOT-LATE", late, "10");
        stockLot(p, w, "LOT-EARLY", early, "5");
        locationService.adjustBalance(COMPANY, shelfLate.getId(), p.getId(), new BigDecimal("10"));
        locationService.adjustLotBalance(COMPANY, shelfLate.getId(), p.getId(), "LOT-LATE", late, new BigDecimal("10"));
        locationService.adjustBalance(COMPANY, shelfEarly.getId(), p.getId(), new BigDecimal("5"));
        locationService.adjustLotBalance(COMPANY, shelfEarly.getId(), p.getId(), "LOT-EARLY", early, new BigDecimal("5"));

        WmsOutboundHeader draft = new WmsOutboundHeader();
        draft.setWarehouseId(w.getId());
        WmsOutboundItem it = new WmsOutboundItem();
        it.setProductId(p.getId());
        it.setExpectedQty(new BigDecimal("8"));
        WmsOutboundHeader h = outboundService.create(COMPANY, 1L, draft, List.of(it), null, null);

        pickingService.startPicking(COMPANY, h.getId());
        var lines = pickingService.pickLines(COMPANY, h.getId());
        assertThat(lines).hasSize(2);
        var first = lines.stream().filter(l -> "LOT-EARLY".equals(l.getLotNo())).findFirst().orElseThrow();
        var second = lines.stream().filter(l -> "LOT-LATE".equals(l.getLotNo())).findFirst().orElseThrow();
        assertThat(first.getQty()).isEqualByComparingTo("5");   // SKT'si yakın lot tamamen alınır
        assertThat(first.getLocationId()).isEqualTo(shelfEarly.getId());
        assertThat(second.getQty()).isEqualByComparingTo("3");  // kalan geç SKT'li lottan
        assertThat(second.getLocationId()).isEqualTo(shelfLate.getId());

        pickingService.confirmPick(COMPANY, first.getId(), new BigDecimal("5"));
        pickingService.confirmPick(COMPANY, second.getId(), new BigDecimal("3"));
        pickingService.completePicking(COMPANY, h.getId());
        outboundService.dispatch(COMPANY, h.getId(), null, null);

        assertThat(lotQty(p, "LOT-EARLY")).isEqualByComparingTo("0");
        assertThat(lotQty(p, "LOT-LATE")).isEqualByComparingTo("7");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("7");
        assertThat(lotLocationRepository.findByCompanyIdAndLocationIdAndProductIdAndLotNo(COMPANY, staging.getId(), p.getId(), "LOT-EARLY")
                .orElseThrow().getQuantity()).isEqualByComparingTo("0");

        outboundService.cancel(COMPANY, h.getId());
        assertThat(lotQty(p, "LOT-EARLY")).isEqualByComparingTo("5");
        assertThat(lotQty(p, "LOT-LATE")).isEqualByComparingTo("10");
    }

    private BigDecimal lotQty(Product p, String lotNo) {
        return stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId()).stream()
                .filter(l -> lotNo.equals(l.getLotNo())).map(StockLot::getQtyOnHand).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
