package com.serp.web;

import com.serp.domain.workflow.WorkflowDefinition;
import com.serp.domain.workflow.WorkflowTransition;
import com.serp.repository.WorkflowDefinitionRepository;
import com.serp.repository.WorkflowTransitionRepository;
import com.serp.service.WorkflowEngine;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. test.md §15 (RC-4) - Workflow Engine FAZ 1: belge durum grafiğinin SALT-OKUNUR görünümü.
 * Düzenleme (geçiş ekle/çıkar + guard ifadesi) FAZ 2'de. {@code /api/settings/*} → RBAC SYSTEM.
 */
@RestController
@RequestMapping("/api/settings/workflows")
public class WorkflowController {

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

    public record TransitionDto(Long id, String fromState, String toState, String guardExpression,
            String sideEffects, Long approvalRuleId, boolean active, String note) {
        static TransitionDto of(WorkflowTransition t) {
            return new TransitionDto(t.getId(), t.getFromState(), t.getToState(), t.getGuardExpression(),
                    t.getSideEffects(), t.getApprovalRuleId(), t.isActive(), t.getNote());
        }
    }

    @GetMapping
    public List<WorkflowDto> list() {
        return definitionRepository.findAll().stream().map(this::toDto).toList();
    }

    @GetMapping("/{documentType}")
    public WorkflowDto get(@PathVariable String documentType) {
        WorkflowDefinition def = definitionRepository.findById(documentType)
                .orElseThrow(() -> new IllegalArgumentException("Bilinmeyen belge tipi: " + documentType));
        return toDto(def);
    }

    /** Grafik açık uçlu (from -> [to]) - hata mesajı / diyagram için. */
    @GetMapping("/{documentType}/graph")
    public Map<String, java.util.Set<String>> graph(@PathVariable String documentType) {
        return workflowEngine.graph(documentType);
    }

    /** Tabloyu elle değiştirdikten sonra motor önbelleğini tazele (FAZ 2'ye kadar geçici). */
    @PostMapping("/reload")
    public Map<String, Object> reload() {
        workflowEngine.reload();
        return Map.of("status", "ok");
    }

    private WorkflowDto toDto(WorkflowDefinition def) {
        List<TransitionDto> transitions = transitionRepository
                .findByDocumentTypeOrderByFromStateAscToStateAsc(def.getDocumentType())
                .stream().map(TransitionDto::of).toList();
        return new WorkflowDto(def.getDocumentType(), def.getLabel(), def.stateList(), def.getInitialState(),
                def.terminalStateList(), def.getNote(), transitions);
    }
}
