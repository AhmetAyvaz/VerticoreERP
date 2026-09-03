package com.serp.web;

import com.serp.domain.approval.ApprovalRule;
import com.serp.domain.approval.ApprovalStep;
import com.serp.repository.ApprovalRuleRepository;
import com.serp.security.CurrentUser;
import com.serp.service.ApprovalWorkflowService;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - çok kademeli onay: kural tanımı + "Onayımdaki Belgeler". */
@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {

    private final ApprovalWorkflowService service;
    private final ApprovalRuleRepository ruleRepository;

    public ApprovalController(ApprovalWorkflowService service, ApprovalRuleRepository ruleRepository) {
        this.service = service;
        this.ruleRepository = ruleRepository;
    }

    @GetMapping("/rules")
    public List<ApprovalRule> rules() {
        return ruleRepository.findByCompanyIdOrderByDocTypeAscStepOrderAsc(CurrentUser.get().companyId());
    }

    @PostMapping("/rules")
    @Transactional
    public ApprovalRule saveRule(@RequestBody ApprovalRule body) {
        body.setCompanyId(CurrentUser.get().companyId());
        return ruleRepository.save(body);
    }

    @DeleteMapping("/rules/{id}")
    @Transactional
    public void deleteRule(@PathVariable Long id) {
        ruleRepository.findById(id)
                .filter(r -> CurrentUser.get().companyId().equals(r.getCompanyId()))
                .ifPresent(ruleRepository::delete);
    }

    @GetMapping("/pending")
    public List<Map<String, Object>> pending() {
        return service.pending(CurrentUser.get().companyId()).stream().map(ApprovalController::view).toList();
    }

    @GetMapping("/steps")
    public List<Map<String, Object>> steps(@RequestParam String docType, @RequestParam Long docId) {
        return service.stepsOf(CurrentUser.get().companyId(), docType, docId).stream().map(ApprovalController::view).toList();
    }

    @PostMapping("/steps/{id}/act")
    public Map<String, Object> act(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        boolean approve = Boolean.parseBoolean(String.valueOf(body.getOrDefault("approve", "true")));
        String note = body.get("note") == null ? null : String.valueOf(body.get("note"));
        ApprovalStep s = service.act(CurrentUser.get().companyId(), id, CurrentUser.get().userId(), approve, note);
        boolean fully = service.isFullyApproved(s.getCompanyId(), s.getDocType(), s.getDocId());
        Map<String, Object> m = view(s);
        m.put("docFullyApproved", fully);
        return m;
    }

    private static Map<String, Object> view(ApprovalStep s) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", s.getId());
        m.put("docType", s.getDocType());
        m.put("docId", s.getDocId());
        m.put("stepOrder", s.getStepOrder());
        m.put("requiredRole", s.getRequiredRole());
        m.put("requiredUserId", s.getRequiredUserId());
        m.put("status", s.getStatus());
        m.put("note", s.getNote());
        m.put("actedAt", s.getActedAt());
        return m;
    }
}
