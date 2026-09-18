package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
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
 * bkz. PROGRESS madde 241 FAZ 1 - "Dönem Sonu Amortisman Fişi" (DEPRECIATION_POSTED). {@code
 * DepreciationService#postPeriod} madde 239 FAZ 1'den beri {@code PostingRuleEngine}'i HİÇ
 * çağırmıyor (her zaman varlık bazında {@code preResolvedLines} inşa eder) - eski motorla
 * karşılaştırılacak CANLI bir yol yok (`posting_rules`'taki "Donem Sonu Amortisman Fisi" satırı
 * artık erişilemez/ölü). Bu yüzden bu test bir "taşıma" testi: {@code
 * Madde239DepreciationAccountRoutingTest#customAssetAccounts_...}'ün kanıtladığı GERÇEK, çok-
 * varlıklı, çok-hesaplı birleştirme şeklini kullanır, motorun bunu OLDUĞU GİBİ ilettiğini
 * doğrular.
 */
@SpringBootTest
@Transactional
class DynamicPostingEngineDepreciationShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void multiAsset_differentAccounts_mergedAndPassedThroughUnchanged() {
        // bkz. sınıf yorumu - 2 farklı varlık, 2 farklı gider hesabı, AYNI birikmiş amortisman
        // hesabı (DepreciationService#postPeriod'un debitByAccount/creditByAccount merge'ü
        // BİREBİR AYNI şekil).
        List<ResolvedPostingLine> preResolved = List.of(
                new ResolvedPostingLine("770.20", PostingSide.DEBIT, new BigDecimal("500.00")),
                new ResolvedPostingLine("770.02", PostingSide.DEBIT, new BigDecimal("300.00")),
                new ResolvedPostingLine("257.01", PostingSide.CREDIT, new BigDecimal("800.00")));
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.DEPRECIATION_POSTED)
                .sourceDocumentId(202609L)
                .entryDate(LocalDate.of(2026, 9, 30))
                .description("Gölge Karşılaştırma - Dönem Sonu Amortisman")
                .preResolvedLines(preResolved)
                .build();

        Optional<ResolvedPosting> result = dynamicPostingEngine.resolve(ctx);
        assertThat(result).isPresent();
        assertThat(result.get().lines()).containsExactlyInAnyOrderElementsOf(preResolved);

        BigDecimal debit = result.get().lines().stream()
                .filter(l -> l.side() == PostingSide.DEBIT).map(ResolvedPostingLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = result.get().lines().stream()
                .filter(l -> l.side() == PostingSide.CREDIT).map(ResolvedPostingLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(debit).isEqualByComparingTo("800.00");
    }

    @Test
    void noPreResolvedLines_producesNoResult() {
        // bkz. sınıf yorumu - DEPRECIATION_POSTED'ın bulk-rule fallback'i YOK (madde 239 FAZ 1
        // bilinçli kararı); preResolvedLines boşsa motor hiçbir satır üretmemeli.
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.DEPRECIATION_POSTED)
                .sourceDocumentId(1L)
                .entryDate(LocalDate.now())
                .description("Boş senaryo")
                .build();
        assertThat(dynamicPostingEngine.resolve(ctx)).isEmpty();
    }
}
