package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherStatus;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 138 - Depo İçi Lokasyon Transferi (LOCATION_TRANSFER) + tür bazlı fiş no + toplu sihirbaz. */
@SpringBootTest
@Transactional
class Madde138LocationVoucherTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired StockVoucherService voucherService;
    @Autowired WarehouseLocationService locationService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseLocationRepository warehouseLocationRepository;
    @Autowired StockByLocationRepository stockByLocationRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product(String stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M138-" + (seq++));
        p.setProductName("M138 Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal(stock));
        p.setMovingAvgCost(new BigDecimal("10"));
        p.setPurchasePrice(new BigDecimal("10"));
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M138 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        // bkz. PROGRESS madde 166 - WarehouseLocationService#bulkGenerate artık
        // "Lokasyon Takibi Gerekli mi?" işaretli olmayan depoda çalışmayı reddediyor.
        w.setIsLocationRequired(true);
        return warehouseRepository.save(w);
    }

    private WarehouseLocation location(Long warehouseId, String code) {
        WarehouseLocation l = new WarehouseLocation();
        l.setCompanyId(COMPANY);
        l.setWarehouseId(warehouseId);
        l.setCode(code + "-" + (seq++));
        l.setLocationType("BIN");
        return warehouseLocationRepository.save(l);
    }

    private BigDecimal locBalance(Long locationId, Long productId) {
        return stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, locationId, productId)
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO);
    }

    private StockVoucher draftLocationTransfer(Long warehouseId, Long productId, Long src, Long dst, String qty) {
        StockVoucher d = new StockVoucher();
        d.setVoucherType(StockVoucherType.LOCATION_TRANSFER);
        d.setWarehouseId(warehouseId);
        StockVoucherItem it = new StockVoucherItem();
        it.setProductId(productId);
        it.setQuantity(new BigDecimal(qty));
        it.setSourceLocationId(src);
        it.setTargetLocationId(dst);
        return voucherService.create(COMPANY, USER, d, List.of(it));
    }

    @Test
    void locationTransfer_approve_movesLocationBalance_notWarehouseStock_noJournal() {
        Product p = product("100");
        Warehouse w = warehouse();
        WarehouseLocation src = location(w.getId(), "A-01");
        WarehouseLocation dst = location(w.getId(), "A-02");
        locationService.adjustBalance(COMPANY, src.getId(), p.getId(), new BigDecimal("40"));

        StockVoucher v = draftLocationTransfer(w.getId(), p.getId(), src.getId(), dst.getId(), "15");
        assertThat(v.getVoucherNo()).matches("DIT-\\d{4}-\\d{6}");
        // TASLAK: hiçbir şey değişmedi
        assertThat(locBalance(src.getId(), p.getId())).isEqualByComparingTo("40");

        StockVoucher approved = voucherService.approve(COMPANY, v.getId(), USER);
        assertThat(approved.getStatus()).isEqualTo(StockVoucherStatus.APPROVED);
        assertThat(locBalance(src.getId(), p.getId())).isEqualByComparingTo("25");
        assertThat(locBalance(dst.getId(), p.getId())).isEqualByComparingTo("15");
        // genel depo stoğu DEĞİŞMEDİ, yevmiye YOK
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("100");
        assertThat(approved.getJournalEntryId()).isNull();
        assertThat(approved.getTotalCost()).isEqualByComparingTo("0.00");
    }

    @Test
    void locationTransfer_cancel_reversesLocationBalance() {
        Product p = product("50");
        Warehouse w = warehouse();
        WarehouseLocation src = location(w.getId(), "B-01");
        WarehouseLocation dst = location(w.getId(), "B-02");
        locationService.adjustBalance(COMPANY, src.getId(), p.getId(), new BigDecimal("20"));

        StockVoucher v = voucherService.approve(COMPANY,
                draftLocationTransfer(w.getId(), p.getId(), src.getId(), dst.getId(), "8").getId(), USER);
        assertThat(locBalance(src.getId(), p.getId())).isEqualByComparingTo("12");

        StockVoucher cancelled = voucherService.cancel(COMPANY, v.getId(), USER);
        assertThat(cancelled.getStatus()).isEqualTo(StockVoucherStatus.CANCELLED);
        assertThat(locBalance(src.getId(), p.getId())).isEqualByComparingTo("20");
        assertThat(locBalance(dst.getId(), p.getId())).isEqualByComparingTo("0");
    }

    @Test
    void locationTransfer_insufficientSourceBalance_blocked() {
        Product p = product("100");
        Warehouse w = warehouse();
        WarehouseLocation src = location(w.getId(), "C-01");
        WarehouseLocation dst = location(w.getId(), "C-02");
        locationService.adjustBalance(COMPANY, src.getId(), p.getId(), new BigDecimal("3"));

        StockVoucher v = draftLocationTransfer(w.getId(), p.getId(), src.getId(), dst.getId(), "10");
        assertThrows(BusinessRuleViolationException.class, () -> voucherService.approve(COMPANY, v.getId(), USER));
    }

    @Test
    void locationTransfer_locationsMustBelongToVoucherWarehouse_blocked() {
        Product p = product("100");
        Warehouse w1 = warehouse();
        Warehouse w2 = warehouse();
        WarehouseLocation src = location(w1.getId(), "D-01");
        WarehouseLocation foreign = location(w2.getId(), "D-02");
        locationService.adjustBalance(COMPANY, src.getId(), p.getId(), new BigDecimal("50"));

        StockVoucher v = draftLocationTransfer(w1.getId(), p.getId(), src.getId(), foreign.getId(), "5");
        assertThrows(BusinessRuleViolationException.class, () -> voucherService.approve(COMPANY, v.getId(), USER));
    }

    @Test
    void voucherNumber_hasTypePrefix_noDoublePrefix() {
        Warehouse w = warehouse();
        Product p = product("100");
        StockVoucher scrap = new StockVoucher();
        scrap.setVoucherType(StockVoucherType.SCRAP);
        scrap.setDirection("OUT");
        scrap.setWarehouseId(w.getId());
        scrap.setReasonCode("FIRE");
        StockVoucherItem it = new StockVoucherItem();
        it.setProductId(p.getId());
        it.setQuantity(BigDecimal.ONE);
        StockVoucher created = voucherService.create(COMPANY, USER, scrap, List.of(it));
        assertThat(created.getVoucherNo()).matches("FIRE-\\d{4}-\\d{6}");
    }

    @Test
    void bulkLocations_generatesMatrix_skipsDuplicates() {
        Warehouse w = warehouse();
        // 2 bölge × 2 koridor × 2 raf × 2 göz = 16 yaprak (göz)
        WarehouseLocationService.BulkResult r1 = locationService.bulkGenerate(
                COMPANY, w.getId(), List.of("A", "B"), 1, 2, 1, 2, 1, 2, "-", 2, "BIN", true);
        assertThat(r1.created()).isEqualTo(16);
        assertThat(r1.skipped()).isZero();

        WarehouseLocationService.BulkResult r2 = locationService.bulkGenerate(
                COMPANY, w.getId(), List.of("A", "B"), 1, 2, 1, 2, 1, 2, "-", 2, "BIN", true);
        assertThat(r2.created()).isZero();
        assertThat(r2.skipped()).isEqualTo(16);

        // bkz. PROGRESS madde 144/7 - sihirbaz artık Bölge→Koridor→Raf→Göz ara düğümlerini de
        // parent_id zinciriyle üretir: 2 bölge + 4 koridor + 8 raf + 16 göz = 30 kayıt.
        var all = warehouseLocationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(COMPANY, w.getId());
        assertThat(all).hasSize(30);
        assertThat(all).filteredOn(l -> "BIN".equals(l.getLocationType()))
                .hasSize(16)
                .allSatisfy(l -> {
                    assertThat(l.getCode()).matches("[AB]-0[12]-0[12]-0[12]");
                    assertThat(l.getParentId()).isNotNull();
                });
        // her göz'ün parent'ı bir RAF, onun parent'ı KORİDOR, onun parent'ı BÖLGE (kök)
        var byId = all.stream().collect(java.util.stream.Collectors.toMap(l -> l.getId(), l -> l));
        var leaf = all.stream().filter(l -> "A-01-01-01".equals(l.getCode())).findFirst().orElseThrow();
        var rack = byId.get(leaf.getParentId());
        assertThat(rack.getLocationType()).isEqualTo("RACK");
        assertThat(rack.getCode()).isEqualTo("A-01-01");
        var aisle = byId.get(rack.getParentId());
        assertThat(aisle.getLocationType()).isEqualTo("AISLE");
        assertThat(aisle.getCode()).isEqualTo("A-01");
        var zone = byId.get(aisle.getParentId());
        assertThat(zone.getLocationType()).isEqualTo("ZONE");
        assertThat(zone.getCode()).isEqualTo("A");
        assertThat(zone.getParentId()).isNull();
    }
}
