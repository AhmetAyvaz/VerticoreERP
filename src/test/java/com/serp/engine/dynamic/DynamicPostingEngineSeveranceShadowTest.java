package com.serp.engine.dynamic;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingSide;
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
 * bkz. PROGRESS madde 241 FAZ 1 - "Kıdem/İhbar Tazminatı Tahakkuku" (SEVERANCE_POSTED) ailesi.
 * İKİ FARKLI kapsam:
 * <ol>
 *   <li><b>Eşleştirmesiz (bulk-rule) yol</b> - HÂLÂ {@code PostingRuleEngine} üzerinden çalışıyor
 *   (bkz. {@code SeveranceService#postViaBulkRule}), normal gölge karşılaştırmayla kanıtlanır.</li>
 *   <li><b>Eşleştirmeli (preResolvedLines) yol</b> - {@code SeveranceService#
 *   postViaPayrollAccountMappings} ZATEN {@code PostingRuleEngine}'i bypass ediyor (madde 239 FAZ
 *   2'den beri) - eski motorla KARŞILAŞTIRILACAK bir şey YOK. Bunun yerine, {@code
 *   Madde239SeveranceAccountRoutingTest#personnelOverride_...}'ün KANITLADIĞI gerçek çıktı
 *   (770→özel hesap, 335.01/360.01 varsayılanda) burada DOĞRUDAN preResolvedLines olarak verilip
 *   motorun bunu OLDUĞU GİBİ, değiştirmeden taşıdığı doğrulanır (bir "yönlendirme" testi değil,
 *   bir "taşıma" testi - yönlendirme zaten SeveranceService'in kendi, ayrıca test edilmiş işi).</li>
 * </ol>
 */
@SpringBootTest
@Transactional
class DynamicPostingEngineSeveranceShadowTest {

    private static final Long COMPANY = 1L;

    @Autowired PostingRuleEngine postingRuleEngine;
    @Autowired DynamicPostingEngine dynamicPostingEngine;

    @Test
    void bulkRule_noMapping_matchesOldEngine() {
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.SEVERANCE_POSTED)
                .sourceDocumentId(1L)
                .netTotal(new BigDecimal("100000.00"))
                .grandTotal(new BigDecimal("85000.00"))
                .costTotal(new BigDecimal("15000.00"))
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - Kıdem/İhbar (bulk-rule)")
                .build();

        Optional<ResolvedPosting> oldResult = postingRuleEngine.resolve(ctx);
        Optional<ResolvedPosting> newResult = dynamicPostingEngine.resolve(ctx);
        assertThat(oldResult).isPresent();
        assertThat(newResult).isPresent();
        assertThat(grouped(newResult.get().lines())).isEqualTo(grouped(oldResult.get().lines()));
    }

    /** bkz. sınıf yorumu (2) - taşıma testi, `Madde239SeveranceAccountRoutingTest
     * #personnelOverride_routesKidemAndIhbarToOwnAccounts_stayingBalanced`'ın kanıtladığı GERÇEK
     * çıktıyla AYNI şekli kullanır (özel kıdem/ihbar hesabı + varsayılan 335.01/360.01). */
    @Test
    void preResolvedLines_withPersonnelOverride_passThroughUnchanged() {
        List<ResolvedPostingLine> preResolved = List.of(
                new ResolvedPostingLine("999.KIDEM-GIDER", PostingSide.DEBIT, new BigDecimal("73849.32")),
                new ResolvedPostingLine("999.IHBAR-GIDER", PostingSide.DEBIT, new BigDecimal("63000.00")),
                new ResolvedPostingLine("335.01", PostingSide.CREDIT, new BigDecimal("126360.63")),
                new ResolvedPostingLine("360.01", PostingSide.CREDIT, new BigDecimal("10488.69")));
        PostingContext ctx = PostingContext.builder()
                .companyId(COMPANY)
                .eventType(PostingEventType.SEVERANCE_POSTED)
                .sourceDocumentId(2L)
                .entryDate(LocalDate.now())
                .description("Gölge Karşılaştırma - Kıdem/İhbar (kişiye özel eşleştirme)")
                .preResolvedLines(preResolved)
                .build();

        Optional<ResolvedPosting> newResult = dynamicPostingEngine.resolve(ctx);
        assertThat(newResult).isPresent();
        assertThat(newResult.get().lines()).containsExactlyInAnyOrderElementsOf(preResolved);

        // bkz. sınıf yorumu (1) - preResolvedLines DOLU iken bulk-rule (770.10/335.01/360.01
        // sabit) satırları HİÇ karışmamalı - "guardedBy" mantığının doğru çalıştığının kanıtı.
        assertThat(newResult.get().lines()).noneMatch(l -> "770.10".equals(l.accountCode()));

        BigDecimal debit = newResult.get().lines().stream()
                .filter(l -> l.side() == PostingSide.DEBIT).map(ResolvedPostingLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = newResult.get().lines().stream()
                .filter(l -> l.side() == PostingSide.CREDIT).map(ResolvedPostingLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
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
