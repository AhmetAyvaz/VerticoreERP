package com.serp.service;

import com.serp.domain.workflow.WorkflowTransition;
import com.serp.repository.WorkflowTransitionRepository;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. test.md §15 (RC-4) - VERİ-tabanlı belge durum-geçiş motoru. Eski statik
 * {@code SalesOrderStateMachine} / {@code PurchaseOrderStateMachine} / {@code OfferStateMachine} /
 * {@code DeliveryNoteStateMachine} / {@code CheckNoteController.ALLOWED_TRANSITIONS} EnumMap'leri
 * {@code workflow_transition} tablosuna taşındı; bu motor onu okur.
 *
 * <p>FAZ 1: yalnız grafik guard'ı (davranış-korumalı). {@code from == to} → false (self-edge satırı
 * seed edilmez). Geçiş satırı yoksa {@link #assertTransition} 400, {@link #assertTransitionConflict}
 * 409 ({@code BusinessRuleViolationException}) fırlatır — çağıranın eski davranışına göre seçilir.
 *
 * <p>Tablo nadiren değişir; ilk erişimde bellek haritası kurulur, {@link #reload()} ile tazelenir.
 */
@Service
public class WorkflowEngine {

    private static final Logger log = LoggerFactory.getLogger(WorkflowEngine.class);

    private final WorkflowTransitionRepository transitionRepository;

    /** documentType -> (fromState -> allowed toStates). Immutable snapshot; reload ile değişir. */
    private volatile Map<String, Map<String, Set<String>>> cache;

    public WorkflowEngine(WorkflowTransitionRepository transitionRepository) {
        this.transitionRepository = transitionRepository;
    }

    private Map<String, Map<String, Set<String>>> edges() {
        Map<String, Map<String, Set<String>>> local = cache;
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

    private Map<String, Map<String, Set<String>>> build() {
        Map<String, Map<String, Set<String>>> map = new ConcurrentHashMap<>();
        for (WorkflowTransition t : transitionRepository.findByActiveTrue()) {
            map.computeIfAbsent(t.getDocumentType(), k -> new ConcurrentHashMap<>())
                    .computeIfAbsent(t.getFromState(), k -> ConcurrentHashMap.newKeySet())
                    .add(t.getToState());
        }
        log.info("WorkflowEngine: {} belge tipi için geçiş grafiği yüklendi", map.size());
        return map;
    }

    /** Admin UI bir geçiş ekley/çıkardığında çağrılır. */
    public void reload() {
        synchronized (this) {
            cache = build();
        }
    }

    public boolean canTransition(String documentType, String from, String to) {
        if (from == null || to == null || from.equals(to)) {
            return false;
        }
        return edges().getOrDefault(documentType, Map.of()).getOrDefault(from, Set.of()).contains(to);
    }

    /** {@code from} durumundan izinli hedef durumlar (UI + hata mesajı için). */
    public Set<String> allowedNext(String documentType, String from) {
        return new LinkedHashSet<>(edges().getOrDefault(documentType, Map.of()).getOrDefault(from, Set.of()));
    }

    /** Geçersizse 400 ({@code ResponseStatusException}) - eski sipariş/teklif/irsaliye state machine'leri gibi. */
    public void assertTransition(String documentType, String from, String to) {
        if (!canTransition(documentType, from, to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalidMessage(documentType, from, to));
        }
    }

    /** Geçersizse 409 ({@code BusinessRuleViolationException}) - eski çek/senet kontrolü gibi. */
    public void assertTransitionConflict(String documentType, String from, String to) {
        if (!canTransition(documentType, from, to)) {
            throw new BusinessRuleViolationException(invalidMessage(documentType, from, to));
        }
    }

    private String invalidMessage(String documentType, String from, String to) {
        String label = switch (documentType) {
            case "SALES_ORDER" -> "sipariş";
            case "PURCHASE_ORDER" -> "satın alma sipariş";
            case "OFFER" -> "teklif";
            case "DELIVERY_NOTE" -> "irsaliye";
            case "CHECK_NOTE" -> "çek/senet";
            default -> documentType;
        };
        Set<String> allowed = allowedNext(documentType, from);
        String allowedStr = allowed.isEmpty() ? "hiçbir geçiş" : allowed.toString();
        return "Geçersiz " + label + " durum geçişi: " + from + " -> " + to + " (izinli: " + allowedStr + ")";
    }

    /** bkz. test.md §15 - drift guard testi için: bir belge tipinin tam geçiş haritası. */
    public Map<String, Set<String>> graph(String documentType) {
        return edges().getOrDefault(documentType, Map.of()).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> Set.copyOf(e.getValue())));
    }
}
