package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001/002/003]) - Seri/Lot/SKT takibi: FEFO çıkış
 * (ilk biten ilk çıkar) + SKT'si geçmiş parti çıkış blokajı.
 */
@SpringBootTest
@Transactional
class Madde132LotTrackingTest {

    private static final Long COMPANY = 1L;

    @Autowired StockLotService stockLotService;
    @Autowired ProductRepository productRepository;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    private Product trackedProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M132-LOT-" + (seq++));
        p.setProductName("SKT Takipli Urun");
        p.setUnit("ADET");
        p.setTrackingType("LOT_EXPIRY");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    @Test
    void issue_consumesEarliestExpiryFirst_fefo() {
        Product p = trackedProduct();
        stockLotService.receive(COMPANY, p, 1L, new BigDecimal("10"), "LOT-A", null, null, LocalDate.now().plusDays(60), null);
        stockLotService.receive(COMPANY, p, 1L, new BigDecimal("10"), "LOT-B", null, null, LocalDate.now().plusDays(20), null);

        List<StockLotService.Consumption> consumed = stockLotService.issue(COMPANY, p, 1L, new BigDecimal("15"), null);

        assertThat(consumed).hasSize(2);
        assertThat(consumed.get(0).lotNo()).isEqualTo("LOT-B"); // erken SKT önce
        assertThat(consumed.get(0).quantity()).isEqualByComparingTo("10");
        assertThat(consumed.get(1).lotNo()).isEqualTo("LOT-A");
        assertThat(consumed.get(1).quantity()).isEqualByComparingTo("5");

        BigDecimal lotARemaining = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId())
                .stream().filter(l -> "LOT-A".equals(l.getLotNo())).findFirst().orElseThrow().getQtyOnHand();
        assertThat(lotARemaining).isEqualByComparingTo("5");
    }

    /** bkz. PROGRESS madde 208 - yalnızca süresi geçmiş parti varken (geçerli alternatif YOK)
     * FEFO otomatik seçimi hâlâ hata verir - "yetersiz stok" olarak (artık "son kullanma tarihi
     * geçmiş" ile DEĞİL, çünkü otomatik seçim artık süresi geçmiş partiyi FIRLATMAK yerine
     * ATLAR - bkz. issue_expiredLotAutoSkipped_validLotStillUsable). */
    @Test
    void issue_onlyExpiredLotAvailable_stillFailsAsInsufficientStock() {
        Product p = trackedProduct();
        stockLotService.receive(COMPANY, p, 1L, new BigDecimal("10"), "LOT-EXP", null, null, LocalDate.now().minusDays(1), null);

        assertThatThrownBy(() -> stockLotService.issue(COMPANY, p, 1L, new BigDecimal("3"), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("yetersiz")
                .hasMessageContaining("süresi geçmiş");
    }

    /** bkz. PROGRESS madde 208 - canlı bulgu (bug-hunting fork'u, 37. tur): FEFO otomatik
     * seçiminde süresi geçmiş bir parti (erken SKT'si nedeniyle sırada İLK gelen) karşılaşılınca
     * TÜM işlem eskiden iptal edilirdi - sonraki (geçerli) partiler talebi tek başına
     * karşılayabilse bile. Artık süresi geçmiş parti ATLANIR, geçerli parti normal kullanılır. */
    @Test
    void issue_expiredLotAutoSkipped_validLotStillUsable() {
        Product p = trackedProduct();
        stockLotService.receive(COMPANY, p, 1L, new BigDecimal("5"), "LOT-EXP", null, null, LocalDate.now().minusDays(1), null);
        stockLotService.receive(COMPANY, p, 1L, new BigDecimal("10"), "LOT-OK", null, null, LocalDate.now().plusDays(30), null);

        // BUG fixed: eskiden burada "son kullanma tarihi geçmiş" hatasıyla TÜM işlem
        // reddedilirdi - LOT-OK'taki 10 birim hiç denenmeden.
        List<StockLotService.Consumption> consumed = stockLotService.issue(COMPANY, p, 1L, new BigDecimal("8"), null);

        assertThat(consumed).hasSize(1);
        assertThat(consumed.get(0).lotNo()).isEqualTo("LOT-OK");
        assertThat(consumed.get(0).quantity()).isEqualByComparingTo("8");

        BigDecimal expLotRemaining = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, p.getId())
                .stream().filter(l -> "LOT-EXP".equals(l.getLotNo())).findFirst().orElseThrow().getQtyOnHand();
        // Süresi geçmiş parti HİÇ dokunulmadan (5, olduğu gibi) kalmalı.
        assertThat(expLotRemaining).isEqualByComparingTo("5");
    }

    /** bkz. PROGRESS madde 208 - AÇIKÇA seçilmiş (explicitLotNo) bir parti süresi geçmişse
     * OTOMATİK-FEFO'nun aksine hâlâ SERT biçimde engellenir - kullanıcı SPESİFİK olarak o
     * partiyi istemiştir, "başka bir partiyle devam et" burada anlamsızdır. */
    @Test
    void issue_explicitlySelectedExpiredLot_stillHardBlocked() {
        Product p = trackedProduct();
        stockLotService.receive(COMPANY, p, 1L, new BigDecimal("5"), "LOT-EXP", null, null, LocalDate.now().minusDays(1), null);
        stockLotService.receive(COMPANY, p, 1L, new BigDecimal("10"), "LOT-OK", null, null, LocalDate.now().plusDays(30), null);

        assertThatThrownBy(() -> stockLotService.issue(COMPANY, p, 1L, new BigDecimal("3"), "LOT-EXP", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("son kullanma tarihi geçmiş");
    }

    @Test
    void receive_requiresExpiryForLotExpiryProduct() {
        Product p = trackedProduct();
        assertThatThrownBy(() -> stockLotService.receive(COMPANY, p, 1L, new BigDecimal("5"), "LOT-X", null, null, null, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Son Kullanma Tarihi");
    }

    @Test
    void nonTrackedProduct_isNoop() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M132-NOLOT-" + (seq++));
        p.setProductName("Takipsiz");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        p = productRepository.save(p);

        assertThat(stockLotService.isTracked(p)).isFalse();
        assertThat(stockLotService.issue(COMPANY, p, 1L, new BigDecimal("5"), null)).isEmpty();
        assertThat(stockLotService.receive(COMPANY, p, 1L, new BigDecimal("5"), null, null, null, null, null)).isNull();
    }
}
