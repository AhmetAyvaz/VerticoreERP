package com.serp.web;

import com.serp.domain.workflow.WorkflowDefinition;
import com.serp.domain.workflow.WorkflowTransition;
import com.serp.repository.WorkflowDefinitionRepository;
import com.serp.repository.WorkflowTransitionRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.WorkflowEngine;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. test.md §15 (RC-4) - Workflow Engine. FAZ 1: salt-okunur görünüm. FAZ 2: geçiş
 * ekle/çıkar/pasifleştir + SpEL {@code guard_expression}. {@code /api/settings/workflows} yazımı
 * RBAC'te APPROVE seviyesi (bkz. RbacGuardInterceptor - onay adımlarını etkilediğinden SEC-02 gerekçesi).
 */
@RestController
@RequestMapping("/api/settings/workflows")
public class WorkflowController {

    private static final SpelExpressionParser SPEL = new SpelExpressionParser();

    private final WorkflowDefinitionRepository definitionRepository;
    private final WorkflowTransitionRepository transitionRepository;
    private final WorkflowEngine workflowEngine;

    public WorkflowController(WorkflowDefinitionRepository definitionRepository,
            WorkflowTransitionRepository transitionRepository, WorkflowEngine workflowEngine) {
        this.definitionRepository = definitionRepository;
        this.transitionRepository = transitionRepository;
        this.workflowEngine = workflowEngine;
    }

    public record WorkflowDto(String documentType, String label, List<String> states, String initialState,
            List<String> terminalStates, String note, List<TransitionDto> transitions) {}

    public record TransitionDto(Long id, String documentType, String fromState, String toState,
            String guardExpression, String sideEffects, Long approvalRuleId, boolean active, String note, Long version) {
        static TransitionDto of(WorkflowTransition t) {
            return new TransitionDto(t.getId(), t.getDocumentType(), t.getFromState(), t.getToState(),
                    t.getGuardExpression(), t.getSideEffects(), t.getApprovalRuleId(), t.isActive(),
                    t.getNote(), t.getVersion());
        }
    }

    @GetMapping
    public List<WorkflowDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return definitionRepository.findAll().stream().map(def -> toDto(companyId, def)).toList();
    }

    @GetMapping("/{documentType}")
    public WorkflowDto get(@PathVariable String documentType) {
        return toDto(CurrentUser.get().companyId(), requireDefinition(documentType));
    }

    /** Grafik açık uçlu (from -> [to]) - hata mesajı / diyagram için. */
    @GetMapping("/{documentType}/graph")
    public Map<String, java.util.Set<String>> graph(@PathVariable String documentType) {
        requireDefinition(documentType);
        return workflowEngine.graph(CurrentUser.get().companyId(), documentType);
    }

    @PostMapping("/{documentType}/transitions")
    @Transactional
    public ResponseEntity<TransitionDto> create(@PathVariable String documentType, @RequestBody TransitionDto body) {
        Long companyId = CurrentUser.get().companyId();
        WorkflowDefinition def = requireDefinition(documentType);
        String from = requireState(def, body.fromState(), "Kaynak");
        String to = requireState(def, body.toState(), "Hedef");
        if (from.equals(to)) {
            throw new BusinessRuleViolationException("Kaynak ve hedef durum aynı olamaz");
        }
        transitionRepository
                .findByCompanyIdAndDocumentTypeOrderByFromStateAscToStateAsc(companyId, documentType).stream()
                .filter(t -> t.getFromState().equals(from) && t.getToState().equals(to))
                .findAny()
                .ifPresent(t -> { throw new BusinessRuleViolationException("Bu geçiş zaten tanımlı: " + from + " -> " + to); });

        WorkflowTransition t = new WorkflowTransition();
        t.setCompanyId(companyId);
        t.setDocumentType(documentType);
        t.setFromState(from);
        t.setToState(to);
        applyEditable(t, body);
        t.setCreatedBy(CurrentUser.get().userId());
        t.setCreatedAt(LocalDateTime.now());
        WorkflowTransition saved = transitionRepository.saveAndFlush(t);
        workflowEngine.reload();
        return ResponseEntity.status(HttpStatus.CREATED).body(TransitionDto.of(saved));
    }

    @PutMapping("/{documentType}/transitions/{id}")
    @Transactional
    public TransitionDto update(@PathVariable String documentType, @PathVariable Long id, @RequestBody TransitionDto body) {
        Long companyId = CurrentUser.get().companyId();
        WorkflowTransition t = transitionRepository.findById(id)
                .filter(x -> x.getDocumentType().equals(documentType) && companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Geçiş bulunamadı: id=" + id));
        if (body.version() != null && !body.version().equals(t.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(WorkflowTransition.class, id);
        }
        applyEditable(t, body);
        t.setUpdatedBy(CurrentUser.get().userId());
        t.setUpdatedAt(LocalDateTime.now());
        WorkflowTransition saved = transitionRepository.saveAndFlush(t);
        workflowEngine.reload();
        return TransitionDto.of(saved);
    }

    /** Geçişi PASİFLEŞTİRİR (silmez - iz kalır). Yeniden aktifleştirme PUT ile. */
    @DeleteMapping("/{documentType}/transitions/{id}")
    @Transactional
    public void deactivate(@PathVariable String documentType, @PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        transitionRepository.findById(id)
                .filter(x -> x.getDocumentType().equals(documentType) && companyId.equals(x.getCompanyId()))
                .ifPresent(t -> {
                    t.setActive(false);
                    t.setUpdatedBy(CurrentUser.get().userId());
                    t.setUpdatedAt(LocalDateTime.now());
                    transitionRepository.saveAndFlush(t);
                });
        workflowEngine.reload();
    }

    @PostMapping("/reload")
    public Map<String, Object> reload() {
        workflowEngine.reload();
        return Map.of("status", "ok");
    }

    // ---- helpers ----

    private void applyEditable(WorkflowTransition t, TransitionDto body) {
        String guard = body.guardExpression() == null || body.guardExpression().isBlank()
                ? null : body.guardExpression().trim();
        if (guard != null) {
            try {
                SPEL.parseExpression(guard);
            } catch (Exception e) {
                throw new BusinessRuleViolationException("Guard ifadesi geçersiz (SpEL): " + e.getMessage());
            }
        }
        t.setGuardExpression(guard);
        t.setSideEffects(body.sideEffects() == null || body.sideEffects().isBlank() ? null : body.sideEffects().trim());
        t.setApprovalRuleId(body.approvalRuleId());
        t.setActive(body.active());
        t.setNote(body.note() == null || body.note().isBlank() ? null : body.note().trim());
    }

    private WorkflowDefinition requireDefinition(String documentType) {
        return definitionRepository.findById(documentType)
                .orElseThrow(() -> new IllegalArgumentException("Bilinmeyen belge tipi: " + documentType));
    }

    private String requireState(WorkflowDefinition def, String state, String which) {
        String s = state == null ? "" : state.trim().toUpperCase(java.util.Locale.ROOT);
        if (!def.stateList().contains(s)) {
            throw new BusinessRuleViolationException(
                    which + " durum '" + s + "' " + def.getDocumentType() + " için tanımlı değil (geçerli: " + def.stateList() + ")");
        }
        return s;
    }

    private WorkflowDto toDto(Long companyId, WorkflowDefinition def) {
        List<TransitionDto> transitions = transitionRepository
                .findByCompanyIdAndDocumentTypeOrderByFromStateAscToStateAsc(companyId, def.getDocumentType())
                .stream().map(TransitionDto::of).toList();
        return new WorkflowDto(def.getDocumentType(), def.getLabel(), def.stateList(), def.getInitialState(),
                def.terminalStateList(), def.getNote(), transitions);
    }
}
