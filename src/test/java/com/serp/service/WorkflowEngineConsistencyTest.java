package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. test.md §15 (RC-4) - Workflow Engine FAZ 1 davranış-koruma guard'ı: {@code workflow_transition}
 * seed'i, silinen statik state machine'lerin (SalesOrderStateMachine / PurchaseOrderStateMachine /
 * OfferStateMachine / DeliveryNoteStateMachine / CheckNoteController.ALLOWED_TRANSITIONS) grafiğiyle
 * BİREBİR aynı olmalı. Referans haritalar aşağıda dondurulmuştur.
 */
@SpringBootTest
class WorkflowEngineConsistencyTest {

    @Autowired WorkflowEngine engine;

    /** Eski SalesOrderStateMachine.EDGES. */
    private static final Map<String, Set<String>> SALES_ORDER = Map.of(
            "DRAFT", Set.of("PENDING_APPROVAL", "CANCELLED"),
            "PENDING_APPROVAL", Set.of("APPROVED", "DRAFT", "CANCELLED"),
            "APPROVED", Set.of("PARTIALLY_FULFILLED", "FULFILLED", "CANCELLED"),
            "PARTIALLY_FULFILLED", Set.of("FULFILLED", "APPROVED", "CANCELLED"),
            "FULFILLED", Set.of("PARTIALLY_FULFILLED", "CANCELLED"));

    /** Eski PurchaseOrderStateMachine.EDGES. */
    private static final Map<String, Set<String>> PURCHASE_ORDER = Map.of(
            "DRAFT", Set.of("PENDING_APPROVAL", "CANCELLED"),
            "PENDING_APPROVAL", Set.of("APPROVED", "DRAFT", "CANCELLED"),
            "APPROVED", Set.of("PARTIALLY_RECEIVED", "FULFILLED", "CANCELLED"),
            "PARTIALLY_RECEIVED", Set.of("FULFILLED", "APPROVED", "CANCELLED"),
            "FULFILLED", Set.of("PARTIALLY_RECEIVED", "CANCELLED"));

    /** Eski OfferStateMachine.EDGES. */
    private static final Map<String, Set<String>> OFFER = Map.of(
            "DRAFT", Set.of("SENT", "CANCELLED"),
            "SENT", Set.of("ACCEPTED", "REJECTED", "EXPIRED", "CANCELLED"),
            "ACCEPTED", Set.of("CONVERTED_TO_ORDER", "CANCELLED"),
            "REJECTED", Set.of("SENT", "CANCELLED"),
            "EXPIRED", Set.of("SENT", "CANCELLED"));

    /** Eski DeliveryNoteStateMachine.EDGES. */
    private static final Map<String, Set<String>> DELIVERY_NOTE = Map.of(
            "TASLAK", Set.of("KAYDEDILDI"),
            "KAYDEDILDI", Set.of("TASLAK", "ONAYLANDI"),
            "ONAYLANDI", Set.of("TASLAK", "HATA_ALINDI", "GIB_ONAYLANDI", "KISMI_ONAYLANDI", "GIB_REDDEDILDI"),
            "HATA_ALINDI", Set.of("TASLAK", "ONAYLANDI"));

    /** Eski CheckNoteController.ALLOWED_TRANSITIONS (terminal boş setler hariç). */
    private static final Map<String, Set<String>> CHECK_NOTE = Map.of(
            "PORTFOYDE", Set.of("TAHSILDE", "TEMINATA_VERILDI", "CIRO_EDILDI", "TAHSIL_EDILDI", "KARSILIKSIZ", "IADE_EDILDI"),
            "TAHSILDE", Set.of("PORTFOYDE", "TAHSIL_EDILDI", "KARSILIKSIZ"),
            "TEMINATA_VERILDI", Set.of("PORTFOYDE"),
            "TAHSIL_EDILDI", Set.of("KARSILIKSIZ", "IADE_EDILDI"));

    @Test
    void seededGraphMatchesRetiredStateMachines() {
        assertThat(engine.graph(1L, "SALES_ORDER")).isEqualTo(SALES_ORDER);
        assertThat(engine.graph(1L, "PURCHASE_ORDER")).isEqualTo(PURCHASE_ORDER);
        assertThat(engine.graph(1L, "OFFER")).isEqualTo(OFFER);
        assertThat(engine.graph(1L, "DELIVERY_NOTE")).isEqualTo(DELIVERY_NOTE);
        assertThat(engine.graph(1L, "CHECK_NOTE")).isEqualTo(CHECK_NOTE);
    }

    @Test
    void canTransition_rejectsSelfAndUnknownEdges() {
        assertThat(engine.canTransition(1L, "SALES_ORDER", "FULFILLED", "FULFILLED")).isFalse();
        assertThat(engine.canTransition(1L, "SALES_ORDER", "FULFILLED", "APPROVED")).isFalse();
        assertThat(engine.canTransition(1L, "SALES_ORDER", "DRAFT", "PENDING_APPROVAL")).isTrue();
        assertThat(engine.canTransition(1L, "CHECK_NOTE", "CIRO_EDILDI", "PORTFOYDE")).isFalse(); // terminal
    }

    @Test
    void assertTransition_throws400_withAllowedListInMessage() {
        assertThatThrownBy(() -> engine.assertTransition(1L, "SALES_ORDER", "DRAFT", "FULFILLED"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Geçersiz sipariş durum geçişi")
                .hasMessageContaining("PENDING_APPROVAL");
    }

    @Test
    void assertTransitionConflict_throws409_forCheckNote() {
        assertThatThrownBy(() -> engine.assertTransitionConflict(1L, "CHECK_NOTE", "PORTFOYDE", "PORTFOYDE"))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
