package com.serp.engine.dynamic;

import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 241 - {@code PostingRuleEngine.resolve()} ile AYNI dar sözleşme
 * ({@code PostingContext -> Optional<ResolvedPosting>}); {@code JournalPostingService} bu iki
 * motoru (kademeli geçiş boyunca) OLAY BAZINDA seçer (bkz. {@link PostingBlueprintRegistry}
 * sınıf yorumu). Sözleşme dar tutulduğu için döviz çevrimi/dönem kilidi/fiş numarası/VUK 225 fiş
 * tipi/cari damgalama gibi HİÇBİR şey burada tekrarlanmaz - hepsi zaten
 * {@code JournalPostingService}'te, motor değişse de DEĞİŞMEDEN çalışmaya devam eder.
 *
 * <p>Denge kontrolü BİLİNÇLİ olarak {@code PostingRuleEngine#assertBalanced} ile BİREBİR AYNI
 * (KATI eşitlik, yuvarlama toleransı YOK) - Faz 1-3'te gölge karşılaştırma testlerinin eski
 * motorla TAM örtüşmesi için gerekli; {@code FinanceJournalPostingService}'in kuruş-yuvarlama
 * güvenlik ağı, o mekanizma (pathway C) buraya taşınırken (Faz 4) EVRENSEL hale getirilecek.
 */
@Service
public class DynamicPostingEngine {

    private final PostingBlueprintRegistry blueprintRegistry;

    public DynamicPostingEngine(PostingBlueprintRegistry blueprintRegistry) {
        this.blueprintRegistry = blueprintRegistry;
    }

    public Optional<ResolvedPosting> resolve(PostingContext context) {
        List<PostingComponent> components = blueprintRegistry.componentsFor(context.getEventType());
        if (components == null) {
            return Optional.empty();
        }
        List<ResolvedPostingLine> lines = components.stream()
                .filter(c -> c.appliesTo(context))
                .flatMap(c -> c.contribute(context).stream())
                .toList();
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        assertBalanced(context, lines);
        return Optional.of(new ResolvedPosting(null, lines));
    }

    private void assertBalanced(PostingContext context, List<ResolvedPostingLine> lines) {
        BigDecimal debit = sumSide(lines, PostingSide.DEBIT);
        BigDecimal credit = sumSide(lines, PostingSide.CREDIT);
        if (debit.compareTo(credit) != 0) {
            throw new IllegalStateException(
                    "DynamicPostingEngine: '" + context.getEventType() + "' olayı dengeli değil: borç="
                            + debit + " alacak=" + credit);
        }
    }

    private BigDecimal sumSide(List<ResolvedPostingLine> lines, PostingSide side) {
        return lines.stream()
                .filter(l -> l.side() == side)
                .map(ResolvedPostingLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
