package com.serp.engine;

import com.serp.domain.accounting.PostingRule;
import com.serp.domain.accounting.PostingRuleLine;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.condition.ConditionEvaluator;
import com.serp.engine.token.AccountCodeResolver;
import com.serp.repository.PostingRuleRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Parametrik yevmiye kural motoru (Strategy deseniyle - bkz. serp-spec.md
 * SS9.3 ve SS15 madde 2/3). company_id + event_type icin aktif kurallari
 * priority sirasina gore dener, condition_json'i eslesen ilk kurali secer ve
 * satirlarini (posting_rule_lines) hesaba/tutara cozumler.
 */
@Service
public class PostingRuleEngine {

    private final PostingRuleRepository postingRuleRepository;
    private final ConditionEvaluator conditionEvaluator;
    private final AmountBasisResolver amountBasisResolver;
    private final AccountCodeResolver accountCodeResolver;
    private final VatRateAccountRouter vatRateAccountRouter;

    public PostingRuleEngine(
            PostingRuleRepository postingRuleRepository,
            ConditionEvaluator conditionEvaluator,
            AmountBasisResolver amountBasisResolver,
            AccountCodeResolver accountCodeResolver,
            VatRateAccountRouter vatRateAccountRouter) {
        this.postingRuleRepository = postingRuleRepository;
        this.conditionEvaluator = conditionEvaluator;
        this.amountBasisResolver = amountBasisResolver;
        this.accountCodeResolver = accountCodeResolver;
        this.vatRateAccountRouter = vatRateAccountRouter;
    }

    public Optional<ResolvedPosting> resolve(PostingContext context) {
        List<PostingRule> candidates = postingRuleRepository.findByCompanyIdAndEventTypeAndIsActiveTrueOrderByPriorityAsc(
                context.getCompanyId(), context.getEventType());

        for (PostingRule rule : candidates) {
            if (conditionEvaluator.evaluate(rule.getConditionJson(), context)) {
                // bkz. PROGRESS madde 115 QA (FINDING-26) - her kural satırı, KDV oran kırılımına
                // göre oran-bazlı alt hesaplara BÖLÜNEBİLİR (kırılım yoksa 1:1 döner, tam uyumlu).
                List<ResolvedPostingLine> lines = rule.getLines().stream()
                        .sorted(Comparator.comparing(PostingRuleLine::getLineOrder))
                        .flatMap(line -> vatRateAccountRouter.route(
                                accountCodeResolver.resolve(line.getAccountCode(), context),
                                line.getSide(),
                                amountBasisResolver.resolve(line.getAmountBasis(), context),
                                line.getAmountBasis(),
                                context).stream())
                        .toList();
                assertBalanced(rule, lines);
                return Optional.of(new ResolvedPosting(rule, lines));
            }
        }
        return Optional.empty();
    }

    private void assertBalanced(PostingRule rule, List<ResolvedPostingLine> lines) {
        BigDecimal debit = sumSide(lines, PostingSide.DEBIT);
        BigDecimal credit = sumSide(lines, PostingSide.CREDIT);
        if (debit.compareTo(credit) != 0) {
            throw new IllegalStateException(
                    "posting_rule id=" + rule.getId() + " dengeli degil: borc=" + debit + " alacak=" + credit);
        }
        // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu (bölüm 3, gözlem) - "debit==credit==0 da
        // bu eşitliği geçer, sıfır tutarlı bir fiş sessizce üretilebilir" bulgusu İNCELENDİ; bu
        // dosyada bilinçli olarak DÜZELTİLMEDİ - GERÇEK, meşru bir senaryo olan %100 iskontolu
        // (grandTotal=0) bir faturanın onaylanmasını da BLOKE ETME riski taşıyordu (bu proje
        // genelinde her satırın 0 tutarlı olabileceği ayrı bir kural yok) - "düzeltmenin kendisi
        // yeni bir regresyon yaratabilir" riski, düşük-öncelikli bir gözlemi düzeltmeye değecek
        // kadar düşük değildi. Bilinçli olarak DOKUNULMADI olarak kaydedildi (bkz. PROGRESS.md).
    }

    private BigDecimal sumSide(List<ResolvedPostingLine> lines, PostingSide side) {
        return lines.stream()
                .filter(l -> l.side() == side)
                .map(ResolvedPostingLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
