package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import java.math.BigDecimal;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * bkz. PROGRESS madde 116 bölüm 7 (KRİTİK) / bölüm 38.29-32 - eşzamanlı rezervasyon: aynı ürün
 * için N paralel istek TOPLAM kullanılabilir stoğu AŞAMAZ. {@code @Transactional} DEĞİLDİR
 * (paralel thread'ler kendi commit'lerini yapar); veri elle temizlenir.
 *
 * <p>{@link StockReservationService#reserve} tek bir native koşullu {@code UPDATE ... WHERE
 * (current_stock - qty_reserved) >= :qty} kullanır - Postgres satır kilidi sayesinde
 * "oku-değiştir-yaz" arası yarış penceresi YAPISAL OLARAK yoktur.
 */
@SpringBootTest
class StockReservationConcurrencyTest {

    private static final Long COMPANY = 1L;
    private static final int THREADS = 20;
    private static final BigDecimal AVAILABLE = new BigDecimal("100");
    private static final BigDecimal PER_REQUEST = new BigDecimal("10"); // 20 × 10 = 200 > 100

    @Autowired StockReservationService stockReservationService;
    @Autowired ProductRepository productRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private Long productId;
    private String previousPolicy;

    @BeforeEach
    void setup() {
        SystemParameter policy = systemParameterRepository
                .findByCompanyIdAndParamKey(COMPANY, "INV_ALLOW_NEGATIVE_STOCK")
                .orElseThrow();
        previousPolicy = policy.getParamValue();
        policy.setParamValue("BLOCK");
        systemParameterRepository.saveAndFlush(policy);

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("URN-CONC-" + System.nanoTime());
        p.setProductName("Eszamanli Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(AVAILABLE);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        productId = productRepository.saveAndFlush(p).getId();
    }

    @AfterEach
    void cleanup() {
        productRepository.deleteById(productId);
        systemParameterRepository
                .findByCompanyIdAndParamKey(COMPANY, "INV_ALLOW_NEGATIVE_STOCK")
                .ifPresent(sp -> {
                    sp.setParamValue(previousPolicy);
                    systemParameterRepository.saveAndFlush(sp);
                });
    }

    @Test
    void concurrentReservationsNeverExceedAvailableStock() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        Callable<Boolean> task = () -> {
            try {
                stockReservationService.reserve(COMPANY, productId, PER_REQUEST, "conc");
                return true; // rezervasyon başarılı
            } catch (InsufficientStockException e) {
                return false; // reddedildi (beklenen)
            }
        };

        var futures = IntStream.range(0, THREADS).mapToObj(i -> pool.submit(task)).toList();
        long ok = 0;
        for (Future<Boolean> f : futures) {
            if (f.get()) {
                ok++;
            }
        }
        pool.shutdown();

        // Tam olarak 100 / 10 = 10 istek başarılı olmalı, kalan 10 reddedilmeli.
        assertThat(ok).isEqualTo(10);

        Product after = productRepository.findById(productId).orElseThrow();
        assertThat(after.getQtyReserved()).isEqualByComparingTo("100");
        // Kullanılabilir stok ASLA negatife düşmedi.
        assertThat(after.getCurrentStock().subtract(after.getQtyReserved())).isEqualByComparingTo("0");
    }
}
