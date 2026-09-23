package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.StockScrapDocument;
import com.serp.domain.inventory.StockScrapItem;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.InsufficientStockException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 135 BÖLÜM C - fire/zayi fişi, depo-bazlı eksi stok, kit BOM. */
@SpringBootTest
@Transactional
class Madde135BolumCTest {

    private static final Long COMPANY = 1L;

    @Autowired StockScrapService stockScrapService;
    @Autowired AccountRoleService accountRoleService;
    @Autowired StockMovementService stockMovementService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired ProductKitComponentRepository kitComponentRepository;
    @Autowired com.serp.repository.ParameterValueRepository parameterValueRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product(String prefix, BigDecimal stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode(prefix + (seq++));
        p.setProductName(prefix);
        p.setUnit("ADET");
        p.setCurrentStock(stock);
        p.setMovingAvgCost(new BigDecimal("10"));
        return productRepository.save(p);
    }

    private Warehouse warehouse(String negPolicy) {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M135C Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);
        if (negPolicy != null && !negPolicy.isBlank()) {
            // bkz. test.md FP-01 - depo-bazlı politika artık parameter_value (WAREHOUSE scope).
            com.serp.domain.parameter.ParameterValue pv = new com.serp.domain.parameter.ParameterValue();
            pv.setCompanyId(COMPANY);
            pv.setParamKey("INV_ALLOW_NEGATIVE_STOCK");
            pv.setScopeType(com.serp.domain.parameter.catalog.ScopeType.WAREHOUSE);
            pv.setScopeId(w.getId());
            pv.setParamValue(negPolicy);
            pv.setValidFrom(LocalDate.of(2000, 1, 1));
            parameterValueRepository.saveAndFlush(pv);
        }
        return w;
    }

    @Test
    void warehouseLevel_negativeStock_policy_overrides_company() {
        Product p = product("M135C-NEG", new BigDecimal("5"));
        Warehouse blockWh = warehouse("BLOCK");
        try {
            stockMovementService.recordOut(COMPANY, p.getId(), blockWh.getId(),
                    StockMovementType.FATURA_CIKIS, 1L, new BigDecimal("20"), new BigDecimal("10"));
            throw new AssertionError("BLOCK depoda eksi stoğa düşerek çıkış engellenmemiş");
        } catch (InsufficientStockException expected) {
            // beklenen
        }
    }

    @Test
    void scrapDocument_reducesStock_andPostsBalancedJournal_withVatAdjustment() {
        Product p = product("M135C-FIRE", new BigDecimal("100"));

        StockScrapDocument doc = new StockScrapDocument();
        doc.setReasonCode("BOZULMA");
        doc.setVatAdjustment(true);
        StockScrapItem it = new StockScrapItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitCost(new BigDecimal("10"));
        it.setVatRate(new BigDecimal("20"));

        StockScrapDocument saved = stockScrapService.create(COMPANY, doc, List.of(it), 1L);
        assertThat(saved.getTotalCost()).isEqualByComparingTo("100.00");
        assertThat(saved.getTotalVatAdjustment()).isEqualByComparingTo("20.00");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("90");

        JournalEntry e = journalEntryRepository.findById(saved.getJournalEntryId()).orElseThrow();
        List<JournalEntryLine> lines = e.getLines();
        BigDecimal debit = lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(debit).isEqualByComparingTo("120.00");   // 100 maliyet + 20 KDV düzeltmesi
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals("153.01") && l.getCredit().compareTo(new BigDecimal("100")) == 0);
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals(accountRoleService.require(1L, com.serp.domain.accounting.AccountRole.STOCK_SCRAP_VAT_OFFSET)) && l.getCredit().compareTo(new BigDecimal("20")) == 0);
    }

    @Test
    void kitComponents_persistViaRepository() {
        Product kit = product("M135C-KIT", BigDecimal.ZERO);
        kit.setIsKit(true);
        productRepository.save(kit);
        Product c1 = product("M135C-C1", new BigDecimal("50"));
        Product c2 = product("M135C-C2", new BigDecimal("50"));

        ProductKitComponent k1 = new ProductKitComponent();
        k1.setCompanyId(COMPANY);
        k1.setKitProductId(kit.getId());
        k1.setComponentProductId(c1.getId());
        k1.setQuantity(new BigDecimal("2"));
        kitComponentRepository.save(k1);
        ProductKitComponent k2 = new ProductKitComponent();
        k2.setCompanyId(COMPANY);
        k2.setKitProductId(kit.getId());
        k2.setComponentProductId(c2.getId());
        k2.setQuantity(BigDecimal.ONE);
        kitComponentRepository.save(k2);

        assertThat(kitComponentRepository.findByCompanyIdAndKitProductId(COMPANY, kit.getId())).hasSize(2);
    }
}
