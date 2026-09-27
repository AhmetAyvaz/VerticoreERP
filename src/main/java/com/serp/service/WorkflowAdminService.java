package com.serp.service;

import com.serp.domain.workflow.WorkflowDefinition;
import com.serp.domain.workflow.WorkflowTransition;
import com.serp.repository.WorkflowDefinitionRepository;
import com.serp.repository.WorkflowTransitionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md §15 (RC-4) - Workflow Engine FAZ 2 CRUD mantığının TEK gerçek kaynağı. Hem şirket
 * tarafındaki {@code WorkflowController} hem platform panelinden (bkz. kullanıcı direktifi: "Sistem"
 * modülü şirket tarafından kaldırılır, İş Akışı dahil tüm ayarlar platformdan yönetilir -
 * {@code PlatformAdminController#companyWorkflows}) AYNI servis çağrılır, kod tekrar edilmez.
 */
@Service
public class WorkflowAdminService {

    private static final SpelExpressionParser SPEL = new SpelExpressionParser();

    private final WorkflowDefinitionRepository definitionRepository;
    private final WorkflowTransitionRepository transitionRepository;
    private final WorkflowEngine workflowEngine;

    public WorkflowAdminService(WorkflowDefinitionRepository definitionRepository,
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

    @Transactional(readOnly = true)
    public List<WorkflowDto> list(Long companyId) {
        return definitionRepository.findAll().stream().map(def -> toDto(companyId, def)).toList();
    }

    @Transactional(readOnly = true)
    public WorkflowDto get(Long companyId, String documentType) {
        return toDto(companyId, requireDefinition(documentType));
    }

    /** Grafik açık uçlu (from -> [to]) - hata mesajı / diyagram için. */
    @Transactional(readOnly = true)
    public Map<String, java.util.Set<String>> graph(Long companyId, String documentType) {
        requireDefinition(documentType);
        return workflowEngine.graph(companyId, documentType);
    }

    @Transactional
    public TransitionDto create(Long companyId, String documentType, TransitionDto body, Long actorId) {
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
        t.setCreatedBy(actorId);
        t.setCreatedAt(LocalDateTime.now());
        WorkflowTransition saved = transitionRepository.saveAndFlush(t);
        workflowEngine.reload();
        return TransitionDto.of(saved);
    }

    @Transactional
    public TransitionDto update(Long companyId, String documentType, Long id, TransitionDto body, Long actorId) {
        WorkflowTransition t = transitionRepository.findById(id)
                .filter(x -> x.getDocumentType().equals(documentType) && companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Geçiş bulunamadı: id=" + id));
        if (body.version() != null && !body.version().equals(t.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(WorkflowTransition.class, id);
        }
        applyEditable(t, body);
        t.setUpdatedBy(actorId);
        t.setUpdatedAt(LocalDateTime.now());
        WorkflowTransition saved = transitionRepository.saveAndFlush(t);
        workflowEngine.reload();
        return TransitionDto.of(saved);
    }

    /** Geçişi PASİFLEŞTİRİR (silmez - iz kalır). Yeniden aktifleştirme update() ile. */
    @Transactional
    public void deactivate(Long companyId, String documentType, Long id, Long actorId) {
        transitionRepository.findById(id)
                .filter(x -> x.getDocumentType().equals(documentType) && companyId.equals(x.getCompanyId()))
                .ifPresent(t -> {
                    t.setActive(false);
                    t.setUpdatedBy(actorId);
                    t.setUpdatedAt(LocalDateTime.now());
                    transitionRepository.saveAndFlush(t);
                });
        workflowEngine.reload();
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
