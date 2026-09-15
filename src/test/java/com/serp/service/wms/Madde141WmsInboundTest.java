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

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - barkod okutma artık `entryType`'tan BAĞIMSIZ her
     * zaman kullanılabilir; manuel miktar girişiyle BİRLİKTE kullanılabilir (eski "yalnızca BARCODE
     * modu" kısıtı kaldırıldı - bu test eskiden tam tersini doğruluyordu, davranış BİLİNÇLİ değişti). */
    @Test
    void barcodeMode_scanIncrementsByOne_andManualSetAlsoWorksTogether() {
        Product p = product();
        var barcodeRepo = productBarcode(p.getId());
        Warehouse w = warehouse(false);
        w.setInboundEntryType(WmsEntryType.BARCODE);
        warehouseRepository.save(w);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "3");
        assertThat(h.getEntryType()).isEqualTo(WmsEntryType.BARCODE);
        Long itemId = h.getItems().get(0).getId();

        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        WmsInboundHeader h2 = service.get(COMPANY, h.getId());
        assertThat(h2.getItems().get(0).getAcceptedQty()).isEqualByComparingTo("2");

        service.setAcceptedQuantity(COMPANY, h.getId(), itemId, BigDecimal.valueOf(3));
        WmsInboundHeader h3 = service.get(COMPANY, h.getId());
        assertThat(h3.getItems().get(0).getAcceptedQty()).isEqualByComparingTo("3");
    }

    /** bkz. PROGRESS madde 180 - canlı bulgu (bug-hunting fork'u): barkod okutmanın
     * {@code expectedQty}'ye karşı üst sınırı hiç yoktu - bir sensör/tarayıcı çift tetiklemesi
     * sessizce gerçek stoğu şişiriyordu. Varsayılan (override yok) çağrı artık beklenen miktarı
     * aşan okutmayı reddeder. */
    @Test
    void barcodeMode_scanBeyondExpectedQty_isRejectedByDefault() {
        Product p = product();
        var barcodeRepo = productBarcode(p.getId());
        Warehouse w = warehouse(false);
        w.setInboundEntryType(WmsEntryType.BARCODE);
        warehouseRepository.save(w);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "3");
        Long itemId = h.getItems().get(0).getId();

        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        // BUG fixed: eskiden burada 8. okutmaya kadar sessizce artardı.
        assertThrows(BusinessRuleViolationException.class,
                () -> service.scanBarcode(COMPANY, h.getId(), barcodeRepo));
        assertThat(service.get(COMPANY, h.getId()).getItems().stream()
                .filter(it -> it.getId().equals(itemId)).findFirst().orElseThrow().getAcceptedQty())
                .isEqualByComparingTo("3");
    }

    /** bkz. sınıf yorumu üstteki test - `allowOverReceipt=true` ile depo görevlisi bilerek fazla
     * kabulü onaylayabilir; fiş complete()'te COMPLETED yerine OVER_RECEIVED işaretlenir. */
    @Test
    void barcodeMode_scanBeyondExpectedQty_withOverrideMarksHeaderOverReceived() {
        Product p = product();
        var barcodeRepo = productBarcode(p.getId());
        Warehouse w = warehouse(false);
        w.setInboundEntryType(WmsEntryType.BARCODE);
        warehouseRepository.save(w);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "3");

        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        service.scanBarcode(COMPANY, h.getId(), barcodeRepo);
        service.scanBarcode(COMPANY, h.getId(), barcodeRepo, true);
        WmsInboundHeader afterScan = service.get(COMPANY, h.getId());
        assertThat(afterScan.getItems().get(0).getAcceptedQty()).isEqualByComparingTo("4");

        WmsInboundHeader completed = service.complete(COMPANY, h.getId());
        assertThat(completed.getStatus()).isEqualTo(WmsInboundStatus.OVER_RECEIVED);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("4");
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

    /** bkz. PROGRESS madde 172 - canlı bulgu (bug-hunting fork'u): STAGING-IN depo başına tek
     * paylaşılan bir havuz - cancel() eskiden targetLocationId'ye bakmaksızın HER ZAMAN bu havuzu
     * düşürüyordu. Kalem zaten putaway() ile gerçek bir rafa taşınmışsa, STAGING-IN o kalem için
     * zaten sıfırlanmıştı - iptal bu YÜZDEN yanlışlıkla negatife düşüp engelleniyordu (BUG).
     * Düzeltme sonrası iptal gerçek raf lokasyonundan geri almalı. */
    @Test
    void cancel_afterPutaway_reversesFromRealShelfNotStagingPool() {
        Product p = product();
        Warehouse w = warehouse(true);
        WmsInboundHeader h = draft(w.getId(), p.getId(), "10");
        Long itemId = h.getItems().get(0).getId();
        service.setAcceptedQuantity(COMPANY, h.getId(), itemId, new BigDecimal("10"));
        service.complete(COMPANY, h.getId());

        com.serp.domain.inventory.WarehouseLocation shelf = new com.serp.domain.inventory.WarehouseLocation();
        shelf.setCompanyId(COMPANY);
        shelf.setWarehouseId(w.getId());
        shelf.setCode("RAF-M172-" + (seq++));
        shelf.setLocationType("BIN");
        shelf = warehouseLocationRepository.save(shelf);
        service.putaway(COMPANY, itemId, shelf.getId());

        // BUG fixed: eskiden burada "Lokasyon stoğu negatife düşemez (STAGING-IN, kalan: 0)"
        // fırlatırdı - kalem zaten putaway edilmişti, STAGING-IN'de bu kalem için hiç stok yoktu.
        WmsInboundHeader cancelled = service.cancel(COMPANY, h.getId());
        assertThat(cancelled.getStatus()).isEqualTo(WmsInboundStatus.CANCELLED);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("0");
        assertThat(stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, shelf.getId(), p.getId())
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO)).isEqualByComparingTo("0");
    }

    /** bkz. sınıf yorumu üstteki test - aynı zamanda BAŞKA bir fişin (henüz putaway edilmemiş)
     * STAGING-IN'deki GERÇEK stoğunun yanlışlıkla tüketilmediğini doğrular. */
    @Test
    void cancel_afterPutaway_doesNotDrainOtherHeadersStagingBalance() {
        Product p = product();
        Warehouse w = warehouse(true);

        WmsInboundHeader h1 = draft(w.getId(), p.getId(), "10");
        Long item1Id = h1.getItems().get(0).getId();
        service.setAcceptedQuantity(COMPANY, h1.getId(), item1Id, new BigDecimal("10"));
        service.complete(COMPANY, h1.getId());
        com.serp.domain.inventory.WarehouseLocation shelf = new com.serp.domain.inventory.WarehouseLocation();
        shelf.setCompanyId(COMPANY);
        shelf.setWarehouseId(w.getId());
        shelf.setCode("RAF-M172B-" + (seq++));
        shelf.setLocationType("BIN");
        shelf = warehouseLocationRepository.save(shelf);
        service.putaway(COMPANY, item1Id, shelf.getId());

        // İkinci, tamamen bağımsız bir fiş - AYNI ürün, henüz putaway edilmemiş (STAGING-IN'de bekliyor).
        WmsInboundHeader h2 = draft(w.getId(), p.getId(), "7");
        Long item2Id = h2.getItems().get(0).getId();
        service.setAcceptedQuantity(COMPANY, h2.getId(), item2Id, new BigDecimal("7"));
        service.complete(COMPANY, h2.getId());

        service.cancel(COMPANY, h1.getId());

        // BUG fixed: eskiden h1'in iptali h2'nin STAGING-IN'deki GERÇEK 7 birimlik stoğunu
        // yanlışlıkla tüketirdi (aynı paylaşılan havuz) - h2 hâlâ COMPLETED ve dokunulmamış olmalı.
        var stagingLoc = warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(COMPANY, w.getId(), "STAGING-IN").orElseThrow();
        assertThat(stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, stagingLoc.getId(), p.getId())
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO)).isEqualByComparingTo("7");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("7");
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
