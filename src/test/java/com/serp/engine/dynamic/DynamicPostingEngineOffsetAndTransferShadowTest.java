package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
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
 * bkz. PROGRESS madde 241 FAZ 1 - "Cari Bakiye Mahsup Fişi" (CUSTOMER_BALANCE_OFFSET) ve
 * "Kasa/Banka İç Transfer" (INTERNAL_TRANSFER_POSTED) aileleri için gölge karşılaştırma.
 */
@SpringBootTest
@Transactional
class DynamicPostingEngineOffsetAndTransferShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void customerBalanceOffset_matchesOldEngine() {
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.CUSTOMER_BALANCE_OFFSET)
                .sourceDocumentId(1L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - Cari Mahsup")
                .extraFields(Map.of("party_account_code", "120.01", "offset_amount", new BigDecimal("640.00")))
                .build();
        assertShadowMatch(ctx);
    }

    @Test
    void internalTransfer_matchesOldEngine() {
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.INTERNAL_TRANSFER_POSTED)
                .sourceDocumentId(1L)
                .grandTotal(new BigDecimal("3200.00"))
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - İç Transfer")
                .extraFields(Map.of("source_account_code", "100.01", "target_account_code", "102.01"))
                .build();
        assertShadowMatch(ctx);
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
