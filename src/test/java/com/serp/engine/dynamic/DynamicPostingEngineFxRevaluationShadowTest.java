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
 * bkz. PROGRESS madde 241 FAZ 1 - "Kur Değerleme" ({@code FX_REVALUATION_POSTED}) ailesi için
 * gölge karşılaştırma. Bu olay TEK bir event type ama KOŞULA (fx_result=GAIN|LOSS) göre 2
 * karşılıklı şablon arasında dallanıyor - "yapısal istisna"nın (bkz. plan dosyası)
 * `ConditionalComponent` dekoratörüyle nasıl kapsandığının kanıtı.
 */
@SpringBootTest
@Transactional
class DynamicPostingEngineFxRevaluationShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void gain_matchesOldEngine() {
        assertShadowMatch(fxContext("GAIN", "1500.00"));
    }

    @Test
    void loss_matchesOldEngine() {
        assertShadowMatch(fxContext("LOSS", "820.50"));
    }

    private PostingContext fxContext(String fxResult, String amount) {
        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.FX_REVALUATION_POSTED)
                .sourceDocumentId(1L)
                .grandTotal(new BigDecimal(amount))
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - Kur Değerleme")
                .extraFields(Map.of("party_account_code", "120.01", "fx_result", fxResult))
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
