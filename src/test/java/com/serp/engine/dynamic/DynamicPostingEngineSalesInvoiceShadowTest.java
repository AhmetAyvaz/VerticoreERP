package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ProductAccountBreakdownLine;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
import com.serp.engine.VatBreakdownLine;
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
 * bkz. PROGRESS madde 241 FAZ 3 - Satış Faturası ailesi (SALES_INVOICE_APPROVED'ın 5 dallı
 * öncelik zinciri: Tevkifatli-Vadeli/Tevkifatli-Peşin/İstisna/Vadeli/Peşin + İptal + İade + COGS
 * + Kampanya Hediyesi + ÖTV Reklasifikasyonu). Bu, motorun ele aldığı EN karmaşık aile - guard
 * cebirinin (bkz. `PostingBlueprintRegistry#registerSalesInvoiceFamily`) HER dalı gerçekten
 * karşılıklı dışlayıcı hale getirdiğini kanıtlar.
 */
@SpringBootTest
@Transactional
class DynamicPostingEngineSalesInvoiceShadowTest {

    private static final Long COMPANY = 1L;
    private static final Long PRODUCT_ID = 999999L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void vadeli_noWithholding_matchesOldEngine() {
        assertShadowMatch(baseInvoice("CREDIT", null, null, false));
    }

    @Test
    void pesin_standart_matchesOldEngine() {
        assertShadowMatch(baseInvoice("CASH", "STANDARD", null, false));
    }

    @Test
    void pesin_sicakSatis_matchesOldEngine() {
        assertShadowMatch(baseInvoice("CASH", "VAN_SALES", null, false));
    }

    @Test
    void istisna_matchesOldEngine() {
        assertShadowMatch(baseInvoice("CREDIT", null, "ISTISNA", false));
    }

    @Test
    void tevkifatliVadeli_matchesOldEngine() {
        assertShadowMatch(baseInvoice("CREDIT", null, null, true));
    }

    @Test
    void tevkifatliPesin_matchesOldEngine() {
        assertShadowMatch(baseInvoice("CASH", "POS", null, true));
    }

    @Test
    void iptalVadeli_matchesOldEngine() {
        PostingContext approved = baseInvoice("CREDIT", null, null, false);
        assertShadowMatch(approved.toBuilder().eventType(PostingEventType.SALES_INVOICE_CANCELLED).build());
    }

    @Test
    void iptalPesin_matchesOldEngine() {
        PostingContext approved = baseInvoice("CASH", "STANDARD", null, false);
        assertShadowMatch(approved.toBuilder().eventType(PostingEventType.SALES_INVOICE_CANCELLED).build());
    }

    @Test
    void salesReturn_matchesOldEngine() {
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.SALES_RETURN_APPROVED)
                .sourceDocumentId(1L)
                .netTotal(new BigDecimal("500.00"))
                .vatTotal(new BigDecimal("100.00"))
                .grandTotal(new BigDecimal("600.00"))
                .costTotal(new BigDecimal("300.00"))
                .partyType(PartyType.CUSTOMER)
                .partyId(1L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - Satış İadesi")
                .vatBreakdown(List.of(new VatBreakdownLine(new BigDecimal("20"), new BigDecimal("500.00"), new BigDecimal("100.00"), new BigDecimal("300.00"))))
                .build();
        assertShadowMatch(ctx);
    }

    @Test
    void cogsPosted_matchesOldEngine() {
        assertShadowMatch(cogsContext(PostingEventType.COGS_POSTED));
    }

    @Test
    void cogsCancelled_matchesOldEngine() {
        assertShadowMatch(cogsContext(PostingEventType.COGS_CANCELLED));
    }

    @Test
    void promoGiftCogsPosted_matchesOldEngine() {
        assertShadowMatch(cogsContext(PostingEventType.PROMO_GIFT_COGS_POSTED));
    }

    @Test
    void promoGiftCogsCancelled_matchesOldEngine() {
        assertShadowMatch(cogsContext(PostingEventType.PROMO_GIFT_COGS_CANCELLED));
    }

    @Test
    void specialTaxPosted_matchesOldEngine() {
        assertShadowMatch(specialTaxContext(PostingEventType.SPECIAL_TAX_POSTED));
    }

    @Test
    void specialTaxCancelled_matchesOldEngine() {
        assertShadowMatch(specialTaxContext(PostingEventType.SPECIAL_TAX_CANCELLED));
    }

    // ---------------------------------------------------------------------------------------

    private PostingContext baseInvoice(String paymentType, String source, String invoiceType, boolean withholding) {
        BigDecimal net = new BigDecimal("1000.00");
        BigDecimal vat = new BigDecimal("200.00");
        BigDecimal withholdingVat = withholding ? new BigDecimal("140.00") : BigDecimal.ZERO;
        BigDecimal grand = net.add(vat);

        Map<String, Object> extra = new java.util.HashMap<>();
        extra.put("payment_type", paymentType);
        if (invoiceType != null) {
            extra.put("invoice_type", invoiceType);
        }

        PostingContext.PostingContextBuilder builder = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.SALES_INVOICE_APPROVED)
                .sourceDocumentId(1L)
                .netTotal(net)
                .vatTotal(vat)
                .grandTotal(grand)
                .withholdingVatTotal(withholdingVat)
                .partyType(PartyType.CUSTOMER)
                .partyId(1L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - Satış Faturası")
                .extraFields(extra)
                .vatBreakdown(List.of(new VatBreakdownLine(new BigDecimal("20"), net, vat, BigDecimal.ZERO)))
                .productAccountBreakdown(List.of(new ProductAccountBreakdownLine(PRODUCT_ID, null, new BigDecimal("20"), net, vat, BigDecimal.ZERO)));
        if (source != null) {
            builder.source(DocumentSource.valueOf(source));
        }
        return builder.build();
    }

    private PostingContext cogsContext(PostingEventType eventType) {
        BigDecimal cost = new BigDecimal("400.00");
        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(eventType)
                .sourceDocumentId(1L)
                .costTotal(cost)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - " + eventType)
                .productAccountBreakdown(List.of(new ProductAccountBreakdownLine(PRODUCT_ID, null, new BigDecimal("20"), BigDecimal.ZERO, BigDecimal.ZERO, cost)))
                .vatBreakdown(List.of(new VatBreakdownLine(new BigDecimal("20"), BigDecimal.ZERO, BigDecimal.ZERO, cost)))
                .build();
    }

    private PostingContext specialTaxContext(PostingEventType eventType) {
        // bkz. "Ozel Vergiler Reklasifikasyonu" - 600.01'den reklasifiye edilen tutar TAM OLARAK
        // ÖTV+konaklama vergisi toplamı kadardır (denge için grandTotal = specialTaxTotal +
        // accommodationTaxTotal olmalı - fatura bazında değil, reklasifikasyon fişi bazında).
        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(eventType)
                .sourceDocumentId(1L)
                .grandTotal(new BigDecimal("180.00"))
                .specialTaxTotal(new BigDecimal("150.00"))
                .accommodationTaxTotal(new BigDecimal("30.00"))
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - " + eventType)
                .build();
    }

    private void assertShadowMatch(PostingContext ctx) {
        Optional<ResolvedPosting> oldResult = postingRuleEngine.resolve(ctx);
        Optional<ResolvedPosting> newResult = dynamicPostingEngine.resolve(ctx);
        assertThat(oldResult).as("eski motor bir sonuç üretmeli").isPresent();
        assertThat(newResult).as("yeni motor bir sonuç üretmeli").isPresent();
        assertThat(grouped(newResult.get().lines()))
                .as("yeni motor eski motorla BİREBİR aynı üretmeli")
                .isEqualTo(grouped(oldResult.get().lines()));
    }

    private Map<String, BigDecimal> grouped(List<ResolvedPostingLine> lines) {
        Map<String, BigDecimal> map = new TreeMap<>();
        for (ResolvedPostingLine l : lines) {
            if (l.amount() == null || l.amount().signum() == 0) {
                continue;
            }
            map.merge(l.accountCode() + "/" + l.side(), l.amount(), BigDecimal::add);
        }
        return map;
    }
}
