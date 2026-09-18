package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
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
 * bkz. PROGRESS madde 241 FAZ 3 - Alış Faturası ailesi (Tevkifatli/Normal + İptal + İade).
 */
@SpringBootTest
@Transactional
class DynamicPostingEnginePurchaseInvoiceShadowTest {

    private static final Long COMPANY = 1L;
    private static final Long PRODUCT_ID = 999998L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void normal_matchesOldEngine() {
        assertShadowMatch(baseInvoice(PostingEventType.PURCHASE_INVOICE_APPROVED, false));
    }

    @Test
    void withholding_matchesOldEngine() {
        assertShadowMatch(baseInvoice(PostingEventType.PURCHASE_INVOICE_APPROVED, true));
    }

    @Test
    void cancelled_matchesOldEngine() {
        assertShadowMatch(baseInvoice(PostingEventType.PURCHASE_INVOICE_CANCELLED, false));
    }

    @Test
    void purchaseReturn_matchesOldEngine() {
        assertShadowMatch(baseInvoice(PostingEventType.PURCHASE_RETURN_APPROVED, false));
    }

    private PostingContext baseInvoice(PostingEventType eventType, boolean withholding) {
        BigDecimal net = new BigDecimal("1000.00");
        BigDecimal vat = new BigDecimal("200.00");
        BigDecimal withholdingVat = withholding ? new BigDecimal("140.00") : BigDecimal.ZERO;
        BigDecimal grand = net.add(vat);

        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(eventType)
                .sourceDocumentId(1L)
                .netTotal(net)
                .vatTotal(vat)
                .grandTotal(grand)
                .withholdingVatTotal(withholdingVat)
                .partyType(PartyType.SUPPLIER)
                .partyId(1L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - " + eventType)
                .vatBreakdown(List.of(new VatBreakdownLine(new BigDecimal("20"), net, vat, BigDecimal.ZERO)))
                .productAccountBreakdown(List.of(new ProductAccountBreakdownLine(PRODUCT_ID, null, new BigDecimal("20"), net, vat, BigDecimal.ZERO)))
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
