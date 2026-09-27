package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.WorkflowEngine;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** bkz. test.md §15 (RC-4) FAZ 2 - geçiş düzenleme API + SpEL guard değerlendirmesi. */
@SpringBootTest
@Transactional
class WorkflowControllerTest {

    @Autowired WorkflowController controller;
    @Autowired WorkflowEngine engine;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    /** bkz. Spring Test - tx rollback'ten SONRA çalışır: motor önbelleğini commit'li DB durumuna döndür. */
    @org.springframework.test.context.transaction.AfterTransaction
    void reloadEngineAfterRollback() {
        engine.reload();
    }

    private void auth() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, 1L, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @Test
    void list_returnsSeededDefinitions() {
        auth();
        var all = controller.list();
        assertThat(all).extracting(com.serp.service.WorkflowAdminService.WorkflowDto::documentType)
                .contains("SALES_ORDER", "PURCHASE_ORDER", "OFFER", "DELIVERY_NOTE", "CHECK_NOTE");
    }

    @Test
    void create_rejectsUnknownState() {
        auth();
        var body = new com.serp.service.WorkflowAdminService.TransitionDto(null, "SALES_ORDER", "DRAFT", "BANANA",
                null, null, null, true, null, null);
        assertThatThrownBy(() -> controller.create("SALES_ORDER", body))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void create_rejectsInvalidGuardExpression() {
        auth();
        var body = new com.serp.service.WorkflowAdminService.TransitionDto(null, "SALES_ORDER", "DRAFT", "APPROVED",
                "#doc.total >>> 5", null, null, true, null, null);
        assertThatThrownBy(() -> controller.create("SALES_ORDER", body))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void addGuardOnExistingTransition_isEnforced() {
        auth();
        // PENDING_APPROVAL -> APPROVED geçişini bul, guard ekle: yalnız grandTotal <= 500
        var wf = controller.get("SALES_ORDER");
        var target = wf.transitions().stream()
                .filter(t -> t.fromState().equals("PENDING_APPROVAL") && t.toState().equals("APPROVED"))
                .findFirst().orElseThrow();
        var upd = new com.serp.service.WorkflowAdminService.TransitionDto(target.id(), "SALES_ORDER", "PENDING_APPROVAL", "APPROVED",
                "#doc.grandTotal != null and #doc.grandTotal.doubleValue() <= 500", null, null, true,
                "Tutar 500 TL'yi aşan siparişler bu geçişle onaylanamaz", target.version());
        controller.update("SALES_ORDER", target.id(), upd);

        // küçük sipariş → geçer
        var small = new com.serp.domain.order.SalesOrder();
        small.setGrandTotal(new java.math.BigDecimal("300"));
        engine.assertTransition(1L, "SALES_ORDER", "PENDING_APPROVAL", "APPROVED", small);

        // büyük sipariş → 400
        var big = new com.serp.domain.order.SalesOrder();
        big.setGrandTotal(new java.math.BigDecimal("999"));
        assertThatThrownBy(() -> engine.assertTransition(1L, "SALES_ORDER", "PENDING_APPROVAL", "APPROVED", big))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("500 TL");

        // context'siz çağrı guard'lı geçişte 500 verir
        assertThatThrownBy(() -> engine.assertTransition(1L, "SALES_ORDER", "PENDING_APPROVAL", "APPROVED"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void deactivate_removesEdgeFromEngine() {
        auth();
        var wf = controller.get("OFFER");
        var t = wf.transitions().stream()
                .filter(x -> x.fromState().equals("DRAFT") && x.toState().equals("CANCELLED"))
                .findFirst().orElseThrow();
        controller.deactivate("OFFER", t.id());
        assertThat(engine.canTransition(1L, "OFFER", "DRAFT", "CANCELLED")).isFalse();
        assertThat(engine.canTransition(1L, "OFFER", "DRAFT", "SENT")).isTrue();
    }
}
