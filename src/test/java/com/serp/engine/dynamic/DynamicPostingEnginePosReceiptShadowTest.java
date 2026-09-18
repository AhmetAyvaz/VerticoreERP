package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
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
 * bkz. PROGRESS madde 241 FAZ 3 - POS Kasa Fişi Tahsilatı (POS_RECEIPT_POSTED), 5 ödeme
 * bileşeninin (Nakit/Kredi Kartı/Yemek Çeki/Hediye Çeki/Havale) HER biri için ayrı senaryo.
 */
@SpringBootTest
@Transactional
class DynamicPostingEnginePosReceiptShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void nakit_matchesOldEngine() {
        assertShadowMatch(posContext("NAKIT"));
    }

    @Test
    void krediKarti_matchesOldEngine() {
        assertShadowMatch(posContext("KREDI_KARTI"));
    }

    @Test
    void yemekCeki_matchesOldEngine() {
        assertShadowMatch(posContext("YEMEK_CEKI"));
    }

    @Test
    void hediyeCeki_matchesOldEngine() {
        assertShadowMatch(posContext("HEDIYE_CEKI"));
    }

    @Test
    void havale_matchesOldEngine() {
        assertShadowMatch(posContext("HAVALE"));
    }

    private PostingContext posContext(String method) {
        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.POS_RECEIPT_POSTED)
                .sourceDocumentId(1L)
                .grandTotal(new BigDecimal("250.00"))
                .partyType(PartyType.CUSTOMER)
                .partyId(1L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - POS " + method)
                .extraFields(Map.of("pos_leg_method", method))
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
