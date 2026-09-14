package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockVoucherRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 179 - canlı bulgu (bug-hunting fork'u): {@code StockCountingService
 * #complete()} sistem referans miktarını complete() TIKLANDIĞI anda dondurüyordu, fiziksel
 * sayımın yapıldığı an DEĞİL. Sayım ile complete() arasında geçen sürede GERÇEK bir stok
 * hareketi olursa, fark hesaplaması bu iki farklı zaman noktasını kıyaslayıp YÖN DAHİL yanlış
 * sonuç üretebiliyordu. Düzeltme: sistem referansı artık sayımın OLUŞTURULDUĞU anda ({@link
 * com.serp.domain.inventory.StockCountingOpeningBalance}) dondurulur; complete() ile approve()
 * arasında (hatta scan ile complete() arasında) gerçekleşen GERÇEK hareketler farka hiç
 * karışmaz - nihai düzeltme fişi zaten O ANKİ (cari) stoğa göre relatif uygulanacağından, aradaki
 * gerçek hareketler matematiksel olarak farktan bağımsızdır.
 */
@SpringBootTest
@Transactional
class StockCountingTimingTest {

    private static final Long COMPANY = 1L;

    @Autowired StockCountingService stockCountingService;
    @Autowired StockMovementService stockMovementService;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockVoucherRepository stockVoucherRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void basicFlow_noInterveningMovement_producesCorrectDeficit() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        stockMovementService.recordIn(COMPANY, p.getId(), w.getId(),
                com.serp.domain.inventory.StockMovementType.ACILIS, 1L, new BigDecimal("20"), new BigDecimal("10"));

        StockCounting counting = stockCountingService.create(COMPANY, 1L, w.getId(), "Test", "desc", false);
        // Fiziksel sayım: 18 adet (gerçekte 2 eksik).
        stockCountingService.adjust(COMPANY, counting.getId(), 1L, p.getId(), new BigDecimal("18"));

        stockCountingService.complete(COMPANY, counting.getId());
        stockCountingService.approve(COMPANY, counting.getId(), 1L);

        List<StockVoucher> vouchers = stockVoucherRepository.findByCompanyIdAndInventoryCountId(COMPANY, counting.getId());
        assertThat(vouchers).hasSize(1);
        assertThat(vouchers.get(0).getVoucherType()).isEqualTo(StockVoucherType.COUNT_DIFF);
        assertThat(vouchers.get(0).getReasonCode()).isEqualTo("SAYIM_EKSIGI");
        assertThat(vouchers.get(0).getItems().get(0).getQuantity()).isEqualByComparingTo("2");
        // bkz. PROGRESS madde 179 - fişin tarihi sayım BAŞLANGICINI (createdAt) baz almalı.
        assertThat(vouchers.get(0).getVoucherDate()).isEqualTo(counting.getCreatedAt().toLocalDate());
    }

    /** bkz. sınıf yorumu - fork'un canlı bulduğu TAM senaryo: fiziksel sayım 18 (gerçek 2 eksik),
     * complete() ÖNCESİ 3 birimlik GERÇEK bir SCRAP çıkışı oluyor (sistem 20→17). Eski (buggy)
     * davranışta fark = 18-17 = +1 (YANLIŞ YÖN - Sayım Fazlası) çıkardı; doğrusu -2 (Sayım
     * Eksiği) olmalı - complete() anındaki canlı bakiye DEĞİL, sayım BAŞLANGICINDAKİ (20) bakiye
     * referans alınmalı. */
    @Test
    void interveningRealMovementBeforeComplete_doesNotCorruptDiffDirection() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        stockMovementService.recordIn(COMPANY, p.getId(), w.getId(),
                com.serp.domain.inventory.StockMovementType.ACILIS, 1L, new BigDecimal("20"), new BigDecimal("10"));

        StockCounting counting = stockCountingService.create(COMPANY, 1L, w.getId(), "Test", "desc", false);
        // Fiziksel sayım: 18 adet (gerçekte 2 eksik).
        stockCountingService.adjust(COMPANY, counting.getId(), 1L, p.getId(), new BigDecimal("18"));

        // complete() ÖNCESİ GERÇEK bir hareket: 3 birim SCRAP çıkışı (sistem 20 -> 17).
        stockMovementService.recordOut(COMPANY, p.getId(), w.getId(),
                com.serp.domain.inventory.StockMovementType.FIRE_ZAYI, 999L, new BigDecimal("3"), BigDecimal.ZERO);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("17");

        stockCountingService.complete(COMPANY, counting.getId());
        stockCountingService.approve(COMPANY, counting.getId(), 1L);

        List<StockVoucher> vouchers = stockVoucherRepository.findByCompanyIdAndInventoryCountId(COMPANY, counting.getId());
        assertThat(vouchers).hasSize(1);
        // BUG fixed: eskiden burada "SAYIM_FAZLASI" (+1, YANLIŞ YÖN) çıkardı.
        assertThat(vouchers.get(0).getReasonCode()).isEqualTo("SAYIM_EKSIGI");
        assertThat(vouchers.get(0).getItems().get(0).getQuantity()).isEqualByComparingTo("2");

        // Fişi onaylayınca (o anki CARİ 17 stoğa göre relatif uygulanır) nihai stok 17-2=15 olmalı
        // - fiziksel sayımın (18) SCRAP sonrası gerçek karşılığı (18-3=15) ile birebir örtüşür.
        stockVoucherService.approve(COMPANY, vouchers.get(0).getId(), 1L);
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("15");
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M179-" + (seq++));
        product.setProductName("Test Urun M179");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M179 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
