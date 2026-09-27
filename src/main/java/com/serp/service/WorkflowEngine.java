package com.serp.service;

import com.serp.domain.workflow.WorkflowTransition;
import com.serp.repository.WorkflowTransitionRepository;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. test.md §15 (RC-4) - VERİ-tabanlı belge durum-geçiş motoru. Eski statik
 * {@code SalesOrderStateMachine} / {@code PurchaseOrderStateMachine} / {@code OfferStateMachine} /
 * {@code DeliveryNoteStateMachine} / {@code CheckNoteController.ALLOWED_TRANSITIONS} EnumMap'leri
 * {@code workflow_transition} tablosuna taşındı; bu motor onu okur.
 *
 * <p>FAZ 1: grafik guard'ı (davranış-korumalı). FAZ 2: {@code guardExpression} (SpEL, {@code #doc}
 * değişkeni) — {@link #assertTransition(Long, String, String, String, Object)} ile context verilirse
 * değerlendirilir. Context'siz çağrıda guard'lı geçiş 500 verir (çağıran taşınmalı — FAZ 3).
 *
 * <p>V290 - İş Akışı şirket bazlı: her şirketin KENDİ geçiş grafiği var (workflow_transition.company_id).
 * {@code workflow_definition} (belge tipleri/durumlar) yapısal sabit olduğundan global kalır; yalnızca
 * hangi geçişlerin açık olduğu şirkete göre değişir (Şablon Şirket klonlamasıyla taşınır, config-access
 * ekranından şirket bazlı düzenlenir).
 *
 * <p>{@code from == to} → false (self-edge satırı seed edilmez). Geçiş satırı yoksa
 * {@link #assertTransition} 400, {@link #assertTransitionConflict} 409 fırlatır.
 *
 * <p>Tablo nadiren değişir; ilk erişimde bellek haritası kurulur, {@link #reload()} ile tazelenir.
 */
@Service
public class WorkflowEngine {

    private static final Logger log = LoggerFactory.getLogger(WorkflowEngine.class);
    private static final ExpressionParser SPEL = new SpelExpressionParser();

    private final WorkflowTransitionRepository transitionRepository;

    /** companyId -> documentType -> "from->to" -> geçiş (guard dahil). */
    private volatile Map<Long, Map<String, Map<String, WorkflowTransition>>> cache;

    public WorkflowEngine(WorkflowTransitionRepository transitionRepository) {
        this.transitionRepository = transitionRepository;
    }

    private Map<Long, Map<String, Map<String, WorkflowTransition>>> transitions() {
        Map<Long, Map<String, Map<String, WorkflowTransition>>> local = cache;
        if (local == null) {
            synchronized (this) {
                if (cache == null) {
                    cache = build();
                }
                local = cache;
            }
        }
        return local;
    }

    private Map<Long, Map<String, Map<String, WorkflowTransition>>> build() {
        Map<Long, Map<String, Map<String, WorkflowTransition>>> map = new ConcurrentHashMap<>();
        for (WorkflowTransition t : transitionRepository.findByActiveTrue()) {
            map.computeIfAbsent(t.getCompanyId(), k -> new ConcurrentHashMap<>())
                    .computeIfAbsent(t.getDocumentType(), k -> new ConcurrentHashMap<>())
                    .put(edgeKey(t.getFromState(), t.getToState()), t);
        }
        log.info("WorkflowEngine: {} şirket için geçiş grafiği yüklendi", map.size());
        return map;
    }

    /** Admin UI bir geçiş ekley/çıkardığında çağrılır. */
    public void reload() {
        synchronized (this) {
            cache = build();
        }
    }

    private static String edgeKey(String from, String to) {
        return from + "->" + to;
    }

    private WorkflowTransition edge(Long companyId, String documentType, String from, String to) {
        if (from == null || to == null || from.equals(to)) {
            return null;
        }
        return transitions().getOrDefault(companyId, Map.of())
                .getOrDefault(documentType, Map.of()).get(edgeKey(from, to));
    }

    /** Grafikte bu geçiş var mı? (guard DEĞERLENDİRİLMEZ - yalnız yol var mı.) */
    public boolean canTransition(Long companyId, String documentType, String from, String to) {
        return edge(companyId, documentType, from, to) != null;
    }

    /** {@code from} durumundan izinli hedef durumlar (UI + hata mesajı için). */
    public Set<String> allowedNext(Long companyId, String documentType, String from) {
        Set<String> out = new LinkedHashSet<>();
        transitions().getOrDefault(companyId, Map.of()).getOrDefault(documentType, Map.of()).values().forEach(t -> {
            if (t.getFromState().equals(from)) {
                out.add(t.getToState());
            }
        });
        return out;
    }

    /** Geçersizse 400 ({@code ResponseStatusException}). Guard'lı geçişte context zorunlu → bkz. overload. */
    public void assertTransition(Long companyId, String documentType, String from, String to) {
        assertTransition(companyId, documentType, from, to, null);
    }

    /**
     * bkz. test.md §15 FAZ 2 - grafik + (varsa) SpEL guard. {@code doc} guard ifadesinde {@code #doc}
     * olarak erişilir. Guard {@code false} → 400 (guard'ın {@code note}'u varsa mesaj olarak).
     */
    public void assertTransition(Long companyId, String documentType, String from, String to, Object doc) {
        WorkflowTransition t = edge(companyId, documentType, from, to);
        if (t == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalidMessage(companyId, documentType, from, to));
        }
        evaluateGuard(t, doc, HttpStatus.BAD_REQUEST);
    }

    /** Geçersizse 409 ({@code BusinessRuleViolationException}) - eski çek/senet kontrolü gibi. */
    public void assertTransitionConflict(Long companyId, String documentType, String from, String to) {
        assertTransitionConflict(companyId, documentType, from, to, null);
    }

    public void assertTransitionConflict(Long companyId, String documentType, String from, String to, Object doc) {
        WorkflowTransition t = edge(companyId, documentType, from, to);
        if (t == null) {
            throw new BusinessRuleViolationException(invalidMessage(companyId, documentType, from, to));
        }
        evaluateGuard(t, doc, HttpStatus.CONFLICT);
    }

    private void evaluateGuard(WorkflowTransition t, Object doc, HttpStatus failStatus) {
        String guard = t.getGuardExpression();
        if (guard == null || guard.isBlank()) {
            return;
        }
        if (doc == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Workflow geçişi '" + t.getDocumentType() + " " + t.getFromState() + "->" + t.getToState()
                            + "' bir guard ifadesi taşıyor ama çağıran belge context'i geçmedi (kod taşınmalı).");
        }
        boolean ok;
        try {
            Expression expr = SPEL.parseExpression(guard);
            StandardEvaluationContext ctx = new StandardEvaluationContext();
            ctx.setVariable("doc", doc);
            ok = Boolean.TRUE.equals(expr.getValue(ctx, Boolean.class));
        } catch (Exception e) {
            log.warn("Workflow guard değerlendirilemedi ({} {}->{}): {}", t.getDocumentType(),
                    t.getFromState(), t.getToState(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Workflow guard ifadesi hatalı: " + guard);
        }
        if (!ok) {
            String msg = (t.getNote() != null && !t.getNote().isBlank())
                    ? t.getNote()
                    : "Bu durum geçişi için koşul sağlanmıyor: " + guard;
            if (failStatus == HttpStatus.CONFLICT) {
                throw new BusinessRuleViolationException(msg);
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
        }
    }

    private String invalidMessage(Long companyId, String documentType, String from, String to) {
        String label = switch (documentType) {
            case "SALES_ORDER" -> "sipariş";
            case "PURCHASE_ORDER" -> "satın alma sipariş";
            case "OFFER" -> "teklif";
            case "DELIVERY_NOTE" -> "irsaliye";
            case "CHECK_NOTE" -> "çek/senet";
            default -> documentType;
        };
        Set<String> allowed = allowedNext(companyId, documentType, from);
        String allowedStr = allowed.isEmpty() ? "hiçbir geçiş" : allowed.toString();
        return "Geçersiz " + label + " durum geçişi: " + from + " -> " + to + " (izinli: " + allowedStr + ")";
    }

    /** bkz. test.md §15 - drift guard testi + UI diyagramı için: bir belge tipinin tam geçiş haritası. */
    public Map<String, Set<String>> graph(Long companyId, String documentType) {
        Map<String, Set<String>> out = new java.util.LinkedHashMap<>();
        transitions().getOrDefault(companyId, Map.of()).getOrDefault(documentType, Map.of()).values().forEach(t ->
                out.computeIfAbsent(t.getFromState(), k -> new LinkedHashSet<>()).add(t.getToState()));
        return out;
    }
}
