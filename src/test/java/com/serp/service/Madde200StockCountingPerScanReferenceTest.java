package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockVoucherRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 200 (Bug 3) - canlı bulgu (bug-hunting fork'u, 28. tur): madde 179'un
 * kurduğu tasarım - onaydaki farkı sayım OLUŞTURULDUĞU andaki TEK global "opening balance"'a
 * göre hesaplamak - yalnızca gerçek bir stok hareketinin fiziksel taramadan SONRA gerçekleştiği
 * sıralamayı doğru ele alıyordu ({@link StockCountingTimingTest}). Bu fork'un kanıtladığı TERS
 * sıralamada (gerçek hareket fiziksel taramadan ÖNCE gerçekleştiğinde) hatalı, hayalet bir fark
 * üretiyordu - fiziksel sayım aslında CARİ (hareketten sonraki) sistem bakiyesiyle TAM örtüştüğü
 * halde, eski dondurulmuş (hareketten ÖNCEki) referansla kıyaslandığından sahte bir eksik/fazla
 * çıkıyordu. Düzeltme: her okutma/ayarlama olayı artık KENDİ anındaki gerçek bakiyeyi de taşır
 * ({@link com.serp.domain.inventory.StockCountingItem#getSystemQuantityAtEvent()}) - approve()
 * artık ürün başına EN SON olayın taşıdığı bu değeri referans alır, hangi sırada olursa olsun
 * (hareket→tarama VEYA tarama→hareket) doğru sonucu verir.
 */
@SpringBootTest
@Transactional
class Madde200StockCountingPerScanReferenceTest {

    private static final Long COMPANY = 1L;

    @Autowired StockCountingService stockCountingService;
    @Autowired StockMovementService stockMovementService;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockVoucherRepository stockVoucherRepository;

    private long seq = System.nanoTime() % 100000;

    /** bkz. sınıf yorumu - fork'un canlı bulduğu TAM senaryo: sayım oluşturulduktan SONRA ama
     * fiziksel taramadan ÖNCE 5 birimlik GERÇEK bir SCRAP çıkışı oluyor (sistem 20→15); fiziksel
     * sayım bu YENİ gerçekliği doğru yansıtarak 15 sayıyor - GERÇEKTE hiçbir fark YOK. Eski
     * (buggy) davranışta fark = 15 (sayılan) - 20 (sayım-başlangıcı dondurulmuş referans) = -5
     * (HAYALET "Sayım Eksiği") çıkarırdı; doğrusu fark YOK, hiç fiş üretilmemeli. */
    @Test
    void realMovementBeforePhysicalScan_producesNoSpuriousDiff() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        stockMovementService.recordIn(COMPANY, p.getId(), w.getId(),
                StockMovementType.ACILIS, 1L, new BigDecimal("20"), new BigDecimal("10"));

        StockCounting counting = stockCountingService.create(COMPANY, 1L, w.getId(), "Test", "desc", false);

        // Sayım oluşturuldu (opening balance = 20 donduruldu) AMA henüz hiç taranmadı iken
        // GERÇEK bir hareket oluyor: 5 birim SCRAP çıkışı (sistem 20 -> 15).
        stockMovementService.recordOut(COMPANY, p.getId(), w.getId(),
                StockMovementType.FIRE_ZAYI, 999L, new BigDecimal("5"), BigDecimal.ZERO);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("15");

        // Fiziksel sayım ANCAK ŞİMDİ (hareketten SONRA) yapılıyor - doğru şekilde 15 sayıyor,
        // çünkü depoda GERÇEKTEN 15 adet var (SCRAP zaten fiilen çıkarıldı).
        stockCountingService.adjust(COMPANY, counting.getId(), 1L, p.getId(), new BigDecimal("15"));

        stockCountingService.complete(COMPANY, counting.getId());
        stockCountingService.approve(COMPANY, counting.getId(), 1L);

        // BUG fixed: eskiden burada "SAYIM_EKSIGI" (-5, HAYALET fark) çıkardı - artık hiç fiş
        // üretilmiyor, çünkü sayılan (15) ile o anki GERÇEK referans (taramanın KENDİ anındaki
        // bakiye = 15) arasında fark yok.
        List<StockVoucher> vouchers = stockVoucherRepository.findByCompanyIdAndInventoryCountId(COMPANY, counting.getId());
        assertThat(vouchers).isEmpty();
    }

    /** Aynı ters-sıralama senaryosu ama bu kez GERÇEKTEN bir sayım hatası da var: hareket
     * sonrası sistem 15 iken, fiziksel sayım 13 buluyor (gerçekte 2 eksik) - fark doğru şekilde
     * yalnızca GERÇEK eksikliği (2) yansıtmalı, hareketi (5) İKİNCİ KEZ saymamalı. */
    @Test
    void realMovementBeforePhysicalScan_withGenuineDiscrepancy_reflectsOnlyRealDiscrepancy() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        stockMovementService.recordIn(COMPANY, p.getId(), w.getId(),
                StockMovementType.ACILIS, 1L, new BigDecimal("20"), new BigDecimal("10"));

        StockCounting counting = stockCountingService.create(COMPANY, 1L, w.getId(), "Test", "desc", false);

        stockMovementService.recordOut(COMPANY, p.getId(), w.getId(),
                StockMovementType.FIRE_ZAYI, 999L, new BigDecimal("5"), BigDecimal.ZERO);

        // Fiziksel sayım: 13 (hareket sonrası beklenen 15'ten 2 eksik - GERÇEK bir sayım farkı).
        stockCountingService.adjust(COMPANY, counting.getId(), 1L, p.getId(), new BigDecimal("13"));

        stockCountingService.complete(COMPANY, counting.getId());
        stockCountingService.approve(COMPANY, counting.getId(), 1L);

        List<StockVoucher> vouchers = stockVoucherRepository.findByCompanyIdAndInventoryCountId(COMPANY, counting.getId());
        assertThat(vouchers).hasSize(1);
        assertThat(vouchers.get(0).getReasonCode()).isEqualTo("SAYIM_EKSIGI");
        // BUG fixed: eskiden fark = 13 - 20(eski dondurulmuş referans) = -7 (5 birimlik SCRAP'i
        // İKİNCİ KEZ sayardı) çıkardı; doğrusu yalnızca GERÇEK 2 birimlik sayım farkı.
        assertThat(vouchers.get(0).getItems().get(0).getQuantity()).isEqualByComparingTo("2");
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M200-" + (seq++));
        product.setProductName("Test Urun M200");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M200 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
