package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.CategoryRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.ProductAccountMappingDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 239 FAZ 3 - Stok Fişleri (Fire/Zayi, Sayım Fazlası, Stok Açılış) madde
 * 235'in "Stok Hesap Bağlantısı" (ürün/kategori bazlı 153 hesap eşleştirmesi) altyapısına
 * bağlanması. {@link ProductAccountMappingPostingIntegrationTest} İLE AYNI desen - gerçek
 * PostgreSQL, tam yaşam döngüsü. En kritik doğrulama: eşleştirme yokken çıktı BUGÜNKÜ (bu
 * düzeltme ÖNCESİ) sabit "153.01" davranışıyla BİREBİR aynı kalmalı; eşleştirme varsa iptalin
 * (ters kayıt) AYNI override hesabına simetrik düştüğü doğrulanmalı.
 */
@SpringBootTest
@Transactional
class Madde239StockVoucherAccountRoutingTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductAccountMappingService productAccountMappingService;
    @Autowired ChartOfAccountRepository chartOfAccountRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void noMapping_openingApproved_postsToDefault15301_zeroRegression() {
        Product product = persistProduct(null);
        StockVoucher saved = createVoucher(StockVoucherType.OPENING, "IN", product, "10", "100.00");

        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        JournalEntry entry = journalEntryFor(saved.getId(), PostingEventType.STOCK_VOUCHER_OPENING_APPROVED);
        assertLine(entry.getLines(), "153.01", "1000.00", null);
        assertLine(entry.getLines(), "500.01", null, "1000.00");
    }

    @Test
    void productOverride_openingApproved_routesToOverrideAccount() {
        Product product = persistProduct(null);
        persistChartOfAccount("153.77", "Test Stok Acilis Override");
        mapProduct(ProductAccountMappingDimensionType.URUN, product.getId(), "153", "153.77");
        StockVoucher saved = createVoucher(StockVoucherType.OPENING, "IN", product, "5", "100.00");

        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        JournalEntry entry = journalEntryFor(saved.getId(), PostingEventType.STOCK_VOUCHER_OPENING_APPROVED);
        assertLine(entry.getLines(), "153.77", "500.00", null);
        assertLine(entry.getLines(), "500.01", null, "500.00");
        assertThat(entry.getLines()).noneMatch(l -> "153.01".equals(l.getAccountCode()));
    }

    @Test
    void categoryOverride_surplusApproved_usedWhenNoProductSpecificMapping() {
        Category category = persistCategory();
        Product product = persistProduct(category.getId());
        persistChartOfAccount("153.78", "Test Sayim Fazlasi Override");
        mapProduct(ProductAccountMappingDimensionType.URUN_KATEGORISI, category.getId(), "153", "153.78");
        StockVoucher saved = createVoucher(StockVoucherType.COUNT_DIFF, "IN", product, "4", "50.00");

        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        JournalEntry entry = journalEntryFor(saved.getId(), PostingEventType.STOCK_VOUCHER_SURPLUS_APPROVED);
        assertLine(entry.getLines(), "153.78", "200.00", null);
        assertLine(entry.getLines(), "679.02", null, "200.00");
        assertThat(entry.getLines()).noneMatch(l -> "153.01".equals(l.getAccountCode()));
    }

    /** bkz. ProductAccountMappingPostingIntegrationTest#cogsPostedAndCancelled_...
     * "EN KRİTİK doğrulama" İLE AYNI ilke - iptalin (ters kayıt) override hesabına simetrik
     * düştüğü, varsayılan 153.01'e ASLA sızmadığı doğrulanır. */
    @Test
    void productOverride_openingApprovedAndCancelled_reversalStaysSymmetric() {
        Product product = persistProduct(null);
        persistChartOfAccount("153.79", "Test Acilis Reversal Override");
        mapProduct(ProductAccountMappingDimensionType.URUN, product.getId(), "153", "153.79");
        StockVoucher saved = createVoucher(StockVoucherType.OPENING, "IN", product, "3", "200.00");

        stockVoucherService.approve(COMPANY, saved.getId(), 1L);
        JournalEntry approved = journalEntryFor(saved.getId(), PostingEventType.STOCK_VOUCHER_OPENING_APPROVED);
        assertLine(approved.getLines(), "153.79", "600.00", null);

        stockVoucherService.cancel(COMPANY, saved.getId(), 1L);

        JournalEntry cancelled = journalEntryFor(saved.getId(), PostingEventType.STOCK_VOUCHER_OPENING_CANCELLED);
        assertLine(cancelled.getLines(), "153.79", null, "600.00");
        assertLine(cancelled.getLines(), "500.01", "600.00", null);
        assertThat(cancelled.getLines()).noneMatch(l -> "153.01".equals(l.getAccountCode()));
    }

    // ---------------------------------------------------------------------------------------

    private StockVoucher createVoucher(StockVoucherType type, String direction, Product product, String qty, String unitCost) {
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(type);
        draft.setDirection(direction);
        draft.setWarehouseId(persistWarehouse().getId());

        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitCost(new BigDecimal(unitCost));

        return stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
    }

    private JournalEntry journalEntryFor(Long sourceDocumentId, PostingEventType eventType) {
        return journalEntryRepository.findAll().stream()
                .filter(e -> sourceDocumentId.equals(e.getSourceDocumentId()) && e.getSourceEvent() == eventType)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye kaydi bulunamadi: source=" + sourceDocumentId + " event=" + eventType));
    }

    private void mapProduct(ProductAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode, String targetAccountCode) {
        ProductAccountMappingDto dto = new ProductAccountMappingDto();
        dto.setDimensionType(dimensionType);
        dto.setDimensionValueId(dimensionValueId);
        dto.setBaseCode(baseCode);
        dto.setTargetAccountCode(targetAccountCode);
        dto.setIsActive(true);
        productAccountMappingService.create(COMPANY, dto);
    }

    private void persistChartOfAccount(String code, String name) {
        ChartOfAccount a = new ChartOfAccount();
        a.setCompanyId(COMPANY);
        a.setAccountCode(code);
        a.setAccountName(name);
        a.setAccountLevel(AccountLevel.ALT_HESAP);
        a.setIsSelectable(true);
        chartOfAccountRepository.save(a);
    }

    private static void assertLine(List<JournalEntryLine> lines, String account, String debit, String credit) {
        assertThat(lines).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo(account);
            if (debit != null) {
                assertThat(l.getDebit()).isEqualByComparingTo(debit);
            }
            if (credit != null) {
                assertThat(l.getCredit()).isEqualByComparingTo(credit);
            }
        });
    }

    private Product persistProduct(Long categoryId) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M239SV-" + (seq++));
        p.setProductName("M239 Stok Fisi Test Urun " + seq);
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        p.setCategoryId(categoryId);
        return productRepository.save(p);
    }

    private Category persistCategory() {
        Category c = new Category();
        c.setCompanyId(COMPANY);
        c.setName("M239 Stok Fisi Test Kategori " + (seq++));
        return categoryRepository.save(c);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M239 Stok Fisi Test Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
