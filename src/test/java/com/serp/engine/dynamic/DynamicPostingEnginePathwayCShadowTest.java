package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 241 FAZ 4 - pathway C'nin ("FinanceJournalPostingService") kapsadığı 7 olay
 * tipi (Çek/Senet Kabul/Tahsil/Reversed, Senet Reeskontu Posted/Reversed, Yemek Çeki Mutabakatı
 * Posted/Reversed): `posting_rules`'ta BUNLARIN HİÇBİRİ için satır YOK (SQL ile doğrulandı), bu
 * yüzden Depreciation/Severance ile AYNI "taşıma" testi şekli kullanılıyor - eski motorun bu
 * olaylar için HER ZAMAN boş döndüğü + yeni motorun `preResolvedLines`'ı OLDUĞU GİBİ ilettiği
 * kanıtlanıyor. Ayrıca `DynamicPostingEngine`'e Faz 4'te eklenen EVRENSEL kuruş-yuvarlama
 * toleransının (bkz. `FinanceJournalPostingService#withRoundingBalanceLine` ile BİREBİR aynı
 * mantık, ≤1.00 TL) gerçekten çalıştığı da burada doğrulanıyor.
 */
@SpringBootTest
@Transactional
class DynamicPostingEnginePathwayCShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void checkNoteAccepted_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.CHECK_NOTE_ACCEPTED,
                List.of(new ResolvedPostingLine("101.01", PostingSide.DEBIT, new BigDecimal("5000.00")),
                        new ResolvedPostingLine("120.01", PostingSide.CREDIT, new BigDecimal("5000.00"))));
    }

    @Test
    void checkNoteCollected_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.CHECK_NOTE_COLLECTED,
                List.of(new ResolvedPostingLine("102.01", PostingSide.DEBIT, new BigDecimal("5000.00")),
                        new ResolvedPostingLine("101.01", PostingSide.CREDIT, new BigDecimal("5000.00"))));
    }

    @Test
    void checkNoteReversed_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.CHECK_NOTE_REVERSED,
                List.of(new ResolvedPostingLine("120.01", PostingSide.DEBIT, new BigDecimal("5000.00")),
                        new ResolvedPostingLine("101.01", PostingSide.CREDIT, new BigDecimal("5000.00"))));
    }

    @Test
    void noteRediscountPosted_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.NOTE_REDISCOUNT_POSTED,
                List.of(new ResolvedPostingLine("657.01", PostingSide.DEBIT, new BigDecimal("120.00")),
                        new ResolvedPostingLine("122.01", PostingSide.CREDIT, new BigDecimal("120.00"))));
    }

    @Test
    void noteRediscountReversed_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.NOTE_REDISCOUNT_REVERSED,
                List.of(new ResolvedPostingLine("122.01", PostingSide.DEBIT, new BigDecimal("120.00")),
                        new ResolvedPostingLine("657.01", PostingSide.CREDIT, new BigDecimal("120.00"))));
    }

    @Test
    void mealTicketSettlementPosted_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.MEAL_TICKET_SETTLEMENT_POSTED,
                List.of(new ResolvedPostingLine("102.01", PostingSide.DEBIT, new BigDecimal("970.00")),
                        new ResolvedPostingLine("770.31", PostingSide.DEBIT, new BigDecimal("25.00")),
                        new ResolvedPostingLine("191.21", PostingSide.DEBIT, new BigDecimal("5.00")),
                        new ResolvedPostingLine("108.02", PostingSide.CREDIT, new BigDecimal("1000.00"))));
    }

    @Test
    void mealTicketSettlementReversed_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.MEAL_TICKET_SETTLEMENT_REVERSED,
                List.of(new ResolvedPostingLine("108.02", PostingSide.DEBIT, new BigDecimal("1000.00")),
                        new ResolvedPostingLine("770.31", PostingSide.CREDIT, new BigDecimal("25.00")),
                        new ResolvedPostingLine("191.21", PostingSide.CREDIT, new BigDecimal("5.00")),
                        new ResolvedPostingLine("102.01", PostingSide.CREDIT, new BigDecimal("970.00"))));
    }

    @Test
    void stockScrapPosted_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.STOCK_SCRAP_POSTED,
                List.of(new ResolvedPostingLine("689.05", PostingSide.DEBIT, new BigDecimal("300.00")),
                        new ResolvedPostingLine("153.01", PostingSide.CREDIT, new BigDecimal("300.00"))));
    }

    @Test
    void assetDisposalPosted_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.ASSET_DISPOSAL_POSTED,
                List.of(new ResolvedPostingLine("257.01", PostingSide.DEBIT, new BigDecimal("800.00")),
                        new ResolvedPostingLine("100.01", PostingSide.DEBIT, new BigDecimal("300.00")),
                        new ResolvedPostingLine("689.03", PostingSide.DEBIT, new BigDecimal("100.00")),
                        new ResolvedPostingLine("253.01", PostingSide.CREDIT, new BigDecimal("1200.00"))));
    }

    @Test
    void assetRevaluationPosted_oldEngineNeverMatches_newEnginePassesThroughUnchanged() {
        assertOldEngineEmptyAndPassThrough(PostingEventType.ASSET_REVALUATION_POSTED,
                List.of(new ResolvedPostingLine("253.01", PostingSide.DEBIT, new BigDecimal("200.00")),
                        new ResolvedPostingLine("257.01", PostingSide.CREDIT, new BigDecimal("50.00")),
                        new ResolvedPostingLine("522.01", PostingSide.CREDIT, new BigDecimal("150.00"))));
    }

    @Test
    void smallRoundingDiff_autoBalancedWithGainAccount() {
        // bkz. sınıf yorumu - FinanceJournalPostingService.ROUNDING_TOLERANCE ile BİREBİR aynı:
        // borç fazla (0.02 TL) -> ALACAK tarafına FIN_ROUNDING_GAIN_ACCOUNT (679.01) eklenir.
        List<ResolvedPostingLine> preResolved = List.of(
                new ResolvedPostingLine("101.01", PostingSide.DEBIT, new BigDecimal("1000.02")),
                new ResolvedPostingLine("120.01", PostingSide.CREDIT, new BigDecimal("1000.00")));
        PostingContext ctx = ctxFor(PostingEventType.CHECK_NOTE_ACCEPTED, preResolved);

        Optional<ResolvedPosting> result = dynamicPostingEngine.resolve(ctx);
        assertThat(result).isPresent();
        assertThat(result.get().lines()).contains(
                new ResolvedPostingLine("679.01", PostingSide.CREDIT, new BigDecimal("0.02")));

        BigDecimal debit = sumSide(result.get().lines(), PostingSide.DEBIT);
        BigDecimal credit = sumSide(result.get().lines(), PostingSide.CREDIT);
        assertThat(debit).isEqualByComparingTo(credit);
    }

    @Test
    void smallRoundingDiff_creditSideExcess_autoBalancedWithLossAccount() {
        List<ResolvedPostingLine> preResolved = List.of(
                new ResolvedPostingLine("101.01", PostingSide.DEBIT, new BigDecimal("1000.00")),
                new ResolvedPostingLine("120.01", PostingSide.CREDIT, new BigDecimal("1000.50")));
        PostingContext ctx = ctxFor(PostingEventType.CHECK_NOTE_ACCEPTED, preResolved);

        Optional<ResolvedPosting> result = dynamicPostingEngine.resolve(ctx);
        assertThat(result).isPresent();
        assertThat(result.get().lines()).contains(
                new ResolvedPostingLine("689.01", PostingSide.DEBIT, new BigDecimal("0.50")));

        BigDecimal debit = sumSide(result.get().lines(), PostingSide.DEBIT);
        BigDecimal credit = sumSide(result.get().lines(), PostingSide.CREDIT);
        assertThat(debit).isEqualByComparingTo(credit);
    }

    @Test
    void largeImbalance_beyondTolerance_stillRejected() {
        // bkz. sınıf yorumu - tolerans SADECE kuruş farkı içindir (≤1.00 TL); daha büyük bir
        // dengesizlik hâlâ gerçek bir hata olarak reddedilmeli (FinanceJournalPostingService ile
        // BİREBİR aynı davranış).
        List<ResolvedPostingLine> preResolved = List.of(
                new ResolvedPostingLine("101.01", PostingSide.DEBIT, new BigDecimal("1000.00")),
                new ResolvedPostingLine("120.01", PostingSide.CREDIT, new BigDecimal("950.00")));
        PostingContext ctx = ctxFor(PostingEventType.CHECK_NOTE_ACCEPTED, preResolved);

        assertThatThrownBy(() -> dynamicPostingEngine.resolve(ctx)).isInstanceOf(IllegalStateException.class);
    }

    private void assertOldEngineEmptyAndPassThrough(PostingEventType eventType, List<ResolvedPostingLine> preResolved) {
        PostingContext ctx = ctxFor(eventType, preResolved);

        assertThat(postingRuleEngine.resolve(ctx)).as("eski motorda bu olay için KURAL YOK").isEmpty();

        Optional<ResolvedPosting> result = dynamicPostingEngine.resolve(ctx);
        assertThat(result).isPresent();
        assertThat(result.get().lines()).containsExactlyInAnyOrderElementsOf(preResolved);
    }

    private PostingContext ctxFor(PostingEventType eventType, List<ResolvedPostingLine> preResolved) {
        return PostingContext.builder()
                .companyId(COMPANY)
                .eventType(eventType)
                .sourceDocumentId(1L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - " + eventType)
                .preResolvedLines(preResolved)
                .build();
    }

    private BigDecimal sumSide(List<ResolvedPostingLine> lines, PostingSide side) {
        return lines.stream()
                .filter(l -> l.side() == side)
                .map(ResolvedPostingLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
