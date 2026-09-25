package com.serp.engine.dynamic;

import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.ResolvedPostingLine;
import com.serp.service.SystemParameterService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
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
 * <p>bkz. PROGRESS madde 241 FAZ 4 - denge kontrolü artık {@code FinanceJournalPostingService}
 * (pathway C) ile AYNI kuruş-yuvarlama toleransını (≤1.00 TL, {@code FIN_ROUNDING_GAIN_ACCOUNT}/
 * {@code FIN_ROUNDING_LOSS_ACCOUNT} - varsayılan 679.01/689.01) EVRENSEL olarak TÜM olaylara
 * uyguluyor (Faz 1-3'te bu SADECE {@code PostingRuleEngine#assertBalanced} ile BİREBİR eşleşen
 * KATI eşitlikti - gölge testleri kırmadığı doğrulandı, çünkü fark sıfırsa tolerans dalı hiç
 * devreye girmiyor; ≤1.00 TL'lik gerçek yuvarlama farkları YALNIZCA pathway C'nin (Çek/Senet,
 * Senet Reeskontu, Yemek Çeki) o güvenlik ağına muhtaç senaryolarında görülür).
 */
@Service
public class DynamicPostingEngine {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AccountRoleService accountRoleService;


    private final PostingBlueprintRegistry blueprintRegistry;
    private final SystemParameterService systemParameterService;

    public DynamicPostingEngine(PostingBlueprintRegistry blueprintRegistry, SystemParameterService systemParameterService) {
        this.blueprintRegistry = blueprintRegistry;
        this.systemParameterService = systemParameterService;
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
        lines = withRoundingBalanceLine(context, lines);
        assertBalanced(context, lines);
        return Optional.of(new ResolvedPosting(null, lines));
    }

    private List<ResolvedPostingLine> withRoundingBalanceLine(PostingContext context, List<ResolvedPostingLine> lines) {
        BigDecimal debit = sumSide(lines, PostingSide.DEBIT);
        BigDecimal credit = sumSide(lines, PostingSide.CREDIT);
        BigDecimal diff = debit.subtract(credit).setScale(2, RoundingMode.HALF_UP);
        if (diff.compareTo(BigDecimal.ZERO) == 0 || diff.abs().compareTo(systemParameterService.getBigDecimal(context.getCompanyId(), "ACCT_ROUNDING_TOLERANCE", new BigDecimal("1.00"))) > 0) {
            return lines;
        }
        String gainAccount = diff.signum() > 0
                ? accountRoleService.require(context.getCompanyId(), com.serp.domain.accounting.AccountRole.ROUNDING_GAIN) : null;
        String lossAccount = diff.signum() < 0
                ? accountRoleService.require(context.getCompanyId(), com.serp.domain.accounting.AccountRole.ROUNDING_LOSS) : null;
        List<ResolvedPostingLine> withBalance = new ArrayList<>(lines);
        if (diff.compareTo(BigDecimal.ZERO) > 0) {
            // Borç fazla -> ALACAK tarafına "Diğer Olağandışı Gelir" satırı eklenerek dengelenir.
            withBalance.add(new ResolvedPostingLine(gainAccount, PostingSide.CREDIT, diff.abs()));
        } else {
            // Alacak fazla -> borç tarafına "Diğer Olağandışı Gider" eklenir.
            withBalance.add(new ResolvedPostingLine(lossAccount, PostingSide.DEBIT, diff.abs()));
        }
        return withBalance;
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
