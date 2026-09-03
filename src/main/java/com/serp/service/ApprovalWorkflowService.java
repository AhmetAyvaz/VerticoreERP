package com.serp.service;

import com.serp.domain.approval.ApprovalRule;
import com.serp.domain.approval.ApprovalStep;
import com.serp.repository.ApprovalRuleRepository;
import com.serp.repository.ApprovalStepRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - tutar bazlı çok kademeli onay akışı.
 * Bir belge onaya gönderildiğinde {@link #ensureSteps} tutara uyan aktif kuralları
 * {@code approval_steps}'e kopyalar; belge yalnızca TÜM adımlar APPROVED olduğunda tam onaylıdır.
 * Kural tanımlı değilse hiç adım üretilmez ({@link #isFullyApproved} true döner - geriye uyumlu).
 */
@Service
public class ApprovalWorkflowService {

    private final ApprovalRuleRepository ruleRepository;
    private final ApprovalStepRepository stepRepository;

    public ApprovalWorkflowService(ApprovalRuleRepository ruleRepository, ApprovalStepRepository stepRepository) {
        this.ruleRepository = ruleRepository;
        this.stepRepository = stepRepository;
    }

    @Transactional
    public List<ApprovalStep> ensureSteps(Long companyId, String docType, Long docId, BigDecimal amount) {
        List<ApprovalStep> existing = stepRepository.findByCompanyIdAndDocTypeAndDocIdOrderByStepOrderAsc(companyId, docType, docId);
        if (!existing.isEmpty()) {
            return existing;
        }
        BigDecimal amt = amount == null ? BigDecimal.ZERO : amount;
        for (ApprovalRule r : ruleRepository.findByCompanyIdAndDocTypeAndIsActiveTrueOrderByStepOrderAsc(companyId, docType)) {
            boolean inRange = amt.compareTo(nz(r.getMinAmount())) >= 0
                    && (r.getMaxAmount() == null || amt.compareTo(r.getMaxAmount()) <= 0);
            if (!inRange) {
                continue;
            }
            ApprovalStep s = new ApprovalStep();
            s.setCompanyId(companyId);
            s.setDocType(docType);
            s.setDocId(docId);
            s.setStepOrder(r.getStepOrder());
            s.setRequiredRole(r.getRequiredRole());
            s.setRequiredUserId(r.getRequiredUserId());
            s.setStatus("PENDING");
            stepRepository.save(s);
        }
        return stepRepository.findByCompanyIdAndDocTypeAndDocIdOrderByStepOrderAsc(companyId, docType, docId);
    }

    public boolean isFullyApproved(Long companyId, String docType, Long docId) {
        List<ApprovalStep> steps = stepRepository.findByCompanyIdAndDocTypeAndDocIdOrderByStepOrderAsc(companyId, docType, docId);
        return steps.stream().allMatch(s -> "APPROVED".equals(s.getStatus()));
    }

    public boolean isRejected(Long companyId, String docType, Long docId) {
        return stepRepository.findByCompanyIdAndDocTypeAndDocIdOrderByStepOrderAsc(companyId, docType, docId)
                .stream().anyMatch(s -> "REJECTED".equals(s.getStatus()));
    }

    public List<ApprovalStep> pending(Long companyId) {
        return stepRepository.findByCompanyIdAndStatusOrderByCreatedAtAsc(companyId, "PENDING");
    }

    public List<ApprovalStep> stepsOf(Long companyId, String docType, Long docId) {
        return stepRepository.findByCompanyIdAndDocTypeAndDocIdOrderByStepOrderAsc(companyId, docType, docId);
    }

    @Transactional
    public ApprovalStep act(Long companyId, Long stepId, Long userId, boolean approve, String note) {
        ApprovalStep s = stepRepository.findById(stepId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Onay adımı bulunamadı: id=" + stepId));
        if (!"PENDING".equals(s.getStatus())) {
            throw new BusinessRuleViolationException("Bu onay adımı zaten sonuçlandırılmış");
        }
        // sıralı onay: önceki adımlar bitmeden bu adım işlenemez
        List<ApprovalStep> all = stepRepository.findByCompanyIdAndDocTypeAndDocIdOrderByStepOrderAsc(companyId, s.getDocType(), s.getDocId());
        boolean priorPending = all.stream()
                .anyMatch(x -> x.getStepOrder() < s.getStepOrder() && !"APPROVED".equals(x.getStatus()));
        if (priorPending) {
            throw new BusinessRuleViolationException("Önceki onay kademesi tamamlanmadan bu adım onaylanamaz");
        }
        s.setStatus(approve ? "APPROVED" : "REJECTED");
        s.setActedBy(userId);
        s.setActedAt(LocalDateTime.now());
        s.setNote(note);
        return stepRepository.save(s);
    }

    @Transactional
    public void reset(Long companyId, String docType, Long docId) {
        stepRepository.deleteByCompanyIdAndDocTypeAndDocId(companyId, docType, docId);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
