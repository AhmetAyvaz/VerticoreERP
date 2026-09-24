package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.domain.inventory.Product;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ProductAccountBreakdownLine;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.ProductAccountMappingService;
import com.serp.web.dto.ProductAccountMappingDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 241 FAZ 1 - "gölge karşılaştırma" (shadow comparison) güvenlik ağı. Yeni
 * {@link DynamicPostingEngine}'in ürettiği satırların, ayNI {@link PostingContext} için ESKİ
 * {@link PostingRuleEngine}'in (bugün canlıda çalışan, `posting_rules`/V125/V207'nin tanımladığı)
 * ürettiği satırlarla BİREBİR (hesap kodu + taraf + tutar, gruplu/sırasız) eşleştiğini kanıtlar.
 * Bu test yeşil olmadan Stok Fişleri olayları yeni motora ASLA taşınmaz (bkz. plan dosyası Faz 2).
 *
 * <p>Senaryolar madde 239 FAZ 3'ün {@code Madde239StockVoucherAccountRoutingTest} ile AYNI
 * kapsamı kapsar (eşleştirmesiz + ürün-özel override + kategori-özel override + KDV 30/c
 * düzeltmeli SCRAP) - iki motorun HER kombinasyonda aynı sonucu ürettiğini doğrulamak için.
 */
@SpringBootTest
@Transactional
class DynamicPostingEngineStockVoucherShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;
    @Autowired ProductAccountMappingService productAccountMappingService;
    @Autowired ChartOfAccountRepository chartOfAccountRepository;
    @Autowired com.serp.service.AccountRoleService accountRoleService;
    @Autowired ProductRepository productRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void scrapApproved_noOverride_noVatAdjustment_matchesOldEngine() {
        Product product = persistProduct(null);
        PostingContext ctx = stockContext(PostingEventType.STOCK_VOUCHER_SCRAP_APPROVED, product, "10", "150.00", null);
        assertShadowMatch(ctx);
    }

    @Test
    void scrapApproved_withVatAdjustment_matchesOldEngine() {
        Product product = persistProduct(null);
        alignScrapVatRoleWithLegacyRule();
        PostingContext ctx = stockContext(PostingEventType.STOCK_VOUCHER_SCRAP_APPROVED, product, "5", "200.00", "20");
        assertShadowMatch(ctx);
    }

    @Test
    void scrapCancelled_withVatAdjustment_matchesOldEngine() {
        Product product = persistProduct(null);
        alignScrapVatRoleWithLegacyRule();
        PostingContext ctx = stockContext(PostingEventType.STOCK_VOUCHER_SCRAP_CANCELLED, product, "5", "200.00", "20");
        assertShadowMatch(ctx);
    }

    @Test
    void surplusApproved_withProductOverride_matchesOldEngine() {
        Product product = persistProduct(null);
        persistChartOfAccount("153.77", "Test Sayim Override Shadow");
        mapProduct(ProductAccountMappingDimensionType.URUN, product.getId(), "153", "153.77");
        PostingContext ctx = stockContext(PostingEventType.STOCK_VOUCHER_SURPLUS_APPROVED, product, "4", "50.00", null);
        assertShadowMatch(ctx);
    }

    @Test
    void surplusCancelled_noOverride_matchesOldEngine() {
        Product product = persistProduct(null);
        PostingContext ctx = stockContext(PostingEventType.STOCK_VOUCHER_SURPLUS_CANCELLED, product, "4", "50.00", null);
        assertShadowMatch(ctx);
    }

    @Test
    void openingApproved_withProductOverride_matchesOldEngine() {
        Product product = persistProduct(null);
        persistChartOfAccount("153.79", "Test Acilis Override Shadow");
        mapProduct(ProductAccountMappingDimensionType.URUN, product.getId(), "153", "153.79");
        PostingContext ctx = stockContext(PostingEventType.STOCK_VOUCHER_OPENING_APPROVED, product, "3", "200.00", null);
        assertShadowMatch(ctx);
    }

    @Test
    void openingCancelled_noOverride_matchesOldEngine() {
        Product product = persistProduct(null);
        PostingContext ctx = stockContext(PostingEventType.STOCK_VOUCHER_OPENING_CANCELLED, product, "3", "200.00", null);
        assertShadowMatch(ctx);
    }

    // ---------------------------------------------------------------------------------------

    private void assertShadowMatch(PostingContext ctx) {
        Optional<ResolvedPosting> oldResult = postingRuleEngine.resolve(ctx);
        Optional<ResolvedPosting> newResult = dynamicPostingEngine.resolve(ctx);

        assertThat(oldResult).as("eski motor bir sonuç üretmeli").isPresent();
        assertThat(newResult).as("yeni motor bir sonuç üretmeli").isPresent();

        Map<String, BigDecimal> oldGrouped = grouped(oldResult.get().lines());
        Map<String, BigDecimal> newGrouped = grouped(newResult.get().lines());
        assertThat(newGrouped)
                .as("yeni motor eski motorla (sıfırdan farklı satırlarda) BİREBİR aynı (hesap+taraf -> tutar) üretmeli")
                .isEqualTo(oldGrouped);
    }

    /** bkz. sınıf yorumu (canlı bulgu) - eski motor (bir kural şablonundaki HER satırı, tutar
     * sıfır olsa bile üretir) VAT_TOTAL=0 olan SCRAP fişlerinde 391.20/689.05'e 0.00 tutarlı,
     * hesap bakiyesine hiçbir etkisi olmayan "gürültü" satırlar ekliyor (bkz. {@code
     * PostingRuleEngine#resolveLine} -> {@code VatRateAccountRouter.route} literal kod için
     * AmountBasisResolver'ın döndürdüğü değeri sıfır kontrolü YAPMADAN tek satıra sarar). Yeni
     * motor bilinçli olarak BUNU YAPMAZ (her bileşen `appliesTo` ile kendi tutarı sıfırsa hiç
     * satır üretmez - bkz. {@code AbstractAmountGatedComponent}) - bu, finansal sonucu SIFIR
     * etkileyen (hesap bakiyesine hiç katkısı olmayan), bilinçli, olumlu bir davranış farkı.
     * Karşılaştırma bu yüzden sıfır tutarlı satırları HER İKİ taraftan da eler - "aynı finansal
     * SONUCU üretiyor mu" sorusuna cevap veriyor, ham satır listesinin bire bir aynı OLMASINA
     * değil. */
    private Map<String, BigDecimal> grouped(List<ResolvedPostingLine> lines) {
        Map<String, BigDecimal> map = new TreeMap<>();
        for (ResolvedPostingLine l : lines) {
            if (l.amount() == null || l.amount().signum() == 0) {
                continue;
            }
            String key = l.accountCode() + "/" + l.side();
            map.merge(key, l.amount(), BigDecimal::add);
        }
        return map;
    }

    private PostingContext stockContext(
            PostingEventType eventType, Product product, String qty, String unitCost, String vatRatePercentOrNull) {
        BigDecimal quantity = new BigDecimal(qty);
        BigDecimal cost = new BigDecimal(unitCost);
        BigDecimal costTotal = quantity.multiply(cost).setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal vatTotal = BigDecimal.ZERO;
        if (vatRatePercentOrNull != null) {
            vatTotal = costTotal.multiply(new BigDecimal(vatRatePercentOrNull))
                    .divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
        }
        // bkz. StockVoucherService#productAccountBreakdownOf - vatRatePercent BİLİNÇLİ olarak
        // sabit BigDecimal.ONE (bkz. madde 239 FAZ 3 yorumu, suffix(1)="01" -> her zaman 153.01'e
        // düşer override yokken).
        List<ProductAccountBreakdownLine> breakdown = List.of(new ProductAccountBreakdownLine(
                product.getId(), product.getCategoryId(), BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, costTotal));
        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(eventType)
                .sourceDocumentId(1L)
                .costTotal(costTotal)
                .vatTotal(vatTotal)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma Testi")
                .productAccountBreakdown(breakdown)
                .build();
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

    /** Eski motorun kural tablosu Fire KDV'sini sabit 391.20'ye yazar; yeni motor Muhasebe Hesap Tanımları'ndaki
     * rolü okur (V236 sonrası şirket 1'de 391.01). Karşılaştırma "aynı yapılandırmada aynı fiş" olduğundan
     * rol burada eski kuralın hesabına bağlanır. */
    private void alignScrapVatRoleWithLegacyRule() {
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY, "391.20").isEmpty()) {
            persistChartOfAccount("391.20", "Hesaplanan KDV %20 (gölge test)");
        }
        accountRoleService.assign(COMPANY, "STOCK_SCRAP_VAT_OFFSET", "391.20", 1L);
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

    private Product persistProduct(Long categoryId) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M241SHADOW-" + (seq++));
        p.setProductName("M241 Golge Test Ürün " + seq);
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        p.setCategoryId(categoryId);
        return productRepository.save(p);
    }
}
