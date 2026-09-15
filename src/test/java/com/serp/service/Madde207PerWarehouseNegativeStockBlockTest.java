package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WarehouseStockRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 207 - canlı bulgu (bug-hunting fork'u, 36. tur): {@code
 * StockMovementService#adjustProductStock}'un {@code INV_ALLOW_NEGATIVE_STOCK=BLOCK} ön-kontrolü
 * her zaman ürünün ŞİRKET GENELİ toplam stoğuna ({@code products.current_stock}) bakıyordu. Bir
 * ürün birden fazla depoda bulunduğunda, TEK bir depodan o depoda fiilen mevcut olandan FAZLA
 * çekilse bile şirket geneli toplam hâlâ pozitifse BLOCK politikası hiç tetiklenmiyordu ve o
 * depo {@code warehouse_stock.quantity}'de SESSİZCE eksiye düşüyordu. Canlı kanıt: iki depoda
 * 10'ar adet (toplam 20) olan bir ürün, BLOCK politikasında TEK bir depodan 15 adetlik doğrudan
 * Satış Faturası ile APPROVED oldu, o depo -5'e düştü (bkz. gerçek backend + gerçek DB kanıtı,
 * ürün id=44051, depo id=3, {@code POST /api/sales/invoices/9290/approve}).
 *
 * <p>Düzeltme: {@code warehouse_stock} satırı bu ürün+depo için zaten takip ediliyorsa (en az bir
 * önceki hareketten satır varsa) kontrol GERÇEK depo bazlı kalan miktara göre yapılır; satır hiç
 * oluşmamışsa (testlerin doğrudan {@code product.currentStock} yazdığı eski kurgular gibi)
 * geriye dönük uyumluluk için eski (global) davranışa düşülür - bu yüzden bu testte {@code
 * warehouse_stock} satırları BİLİNÇLİ OLARAK {@link StockMovementService#recordIn} ile (doğrudan
 * entity yazımıyla DEĞİL) oluşturulur.
 */
@SpringBootTest
@Transactional
class Madde207PerWarehouseNegativeStockBlockTest {

    private static final Long COMPANY = 1L;

    @Autowired StockMovementService stockMovementService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseStockRepository warehouseStockRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    private void setParam(String key, String v) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresent(sp -> {
            sp.setParamValue(v);
            systemParameterRepository.save(sp);
        });
    }

    @Test
    void blockPolicy_rejectsOutboundExceedingSpecificWarehouseStock_evenWhenCompanyTotalSufficient() {
        setParam("INV_ALLOW_NEGATIVE_STOCK", "BLOCK");
        try {
            Product product = persistProduct();
            Warehouse warehouseA = persistWarehouse();
            Warehouse warehouseB = persistWarehouse();

            // 10 birim depo A'ya, 10 birim depo B'ye - sirket geneli toplam 20.
            stockMovementService.recordIn(COMPANY, product.getId(), warehouseA.getId(),
                    StockMovementType.ACILIS, 1L, new BigDecimal("10"), new BigDecimal("100"));
            stockMovementService.recordIn(COMPANY, product.getId(), warehouseB.getId(),
                    StockMovementType.ACILIS, 1L, new BigDecimal("10"), new BigDecimal("100"));
            assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                    .isEqualByComparingTo("20");

            // BUG fixed: depo B'de yalnizca 10 birim varken 15 birim cikis - sirket geneli
            // toplam (20) yeterli gorundugunden eskiden bu cagri BASARIYLA gecerdi ve depo B
            // warehouse_stock.quantity -5'e duserdi. Artik depo-bazli gercek miktara bakildigi
            // icin BLOCK politikasi dogru sekilde reddeder.
            assertThatThrownBy(() -> stockMovementService.recordOut(COMPANY, product.getId(), warehouseB.getId(),
                    StockMovementType.FATURA_CIKIS, 2L, new BigDecimal("15"), new BigDecimal("100")))
                    .isInstanceOf(InsufficientStockException.class)
                    .hasMessageContaining("Stok yetersiz");

            // Hicbir yan etki olmamali - ne depo B ne de sirket geneli toplam degismedi.
            var wsB = warehouseStockRepository.findByCompanyIdAndProductIdAndWarehouseId(
                    COMPANY, product.getId(), warehouseB.getId()).orElseThrow();
            assertThat(wsB.getQuantity()).isEqualByComparingTo("10");
            assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                    .isEqualByComparingTo("20");

            // Ayni depoda (A) 10 birimden 8'i cikartilabilir (yeterli) - regresyon guvencesi.
            stockMovementService.recordOut(COMPANY, product.getId(), warehouseA.getId(),
                    StockMovementType.FATURA_CIKIS, 3L, new BigDecimal("8"), new BigDecimal("100"));
            var wsA = warehouseStockRepository.findByCompanyIdAndProductIdAndWarehouseId(
                    COMPANY, product.getId(), warehouseA.getId()).orElseThrow();
            assertThat(wsA.getQuantity()).isEqualByComparingTo("2");
        } finally {
            setParam("INV_ALLOW_NEGATIVE_STOCK", "ALLOW");
        }
    }

    @Test
    void blockPolicy_legacyFallback_untrackedWarehouseRow_stillUsesCompanyTotal() {
        // Geriye donuk uyumluluk: warehouse_stock satiri hic olusmamissa (urunun currentStock'u
        // dogrudan yazilmis, hicbir recordIn/recordOut cagrilmamis eski/test kurgusu) kontrol
        // eski (global) davranisa duser - bu kombinasyonu kullanan mevcut testler (orn.
        // Madde184KitComponentTest) regressiona ugramaz.
        setParam("INV_ALLOW_NEGATIVE_STOCK", "BLOCK");
        try {
            Product product = persistProduct();
            product.setCurrentStock(new BigDecimal("10"));
            productRepository.save(product);
            Warehouse warehouse = persistWarehouse();

            // warehouse_stock satiri hic yok (dogrudan currentStock yazildi) - global 10 yeterli,
            // 8 cikis basarili olmali (eski davranisla ayni).
            stockMovementService.recordOut(COMPANY, product.getId(), warehouse.getId(),
                    StockMovementType.FATURA_CIKIS, 4L, new BigDecimal("8"), new BigDecimal("100"));
            assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                    .isEqualByComparingTo("2");
        } finally {
            setParam("INV_ALLOW_NEGATIVE_STOCK", "ALLOW");
        }
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M207-" + (seq++));
        p.setProductName("M207 Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M207 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
