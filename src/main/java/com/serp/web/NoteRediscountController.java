package com.serp.web;

import com.serp.domain.accounting.NoteRediscountLine;
import com.serp.domain.accounting.NoteRediscountRun;
import com.serp.security.CurrentUser;
import com.serp.service.NoteRediscountService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - Senet Reeskontu (VUK 281/285) ekranı. */
@RestController
@RequestMapping("/api/accounting/note-rediscount")
public class NoteRediscountController {

    private final NoteRediscountService service;

    public NoteRediscountController(NoteRediscountService service) {
        this.service = service;
    }

    @GetMapping("/preview")
    public Map<String, Object> preview(@RequestParam String valuationDate,
            @RequestParam(required = false) BigDecimal annualRatePct) {
        Long companyId = CurrentUser.get().companyId();
        return summarize(service.preview(companyId, LocalDate.parse(valuationDate), annualRatePct), null);
    }

    @GetMapping("/runs")
    public List<Map<String, Object>> runs() {
        return service.listRuns(CurrentUser.get().companyId()).stream().map(NoteRediscountController::runView).toList();
    }

    @GetMapping("/runs/{id}")
    public Map<String, Object> runDetail(@PathVariable Long id) {
        return summarize(service.linesOf(id), id);
    }

    @PostMapping("/runs")
    public Map<String, Object> create(@RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        BigDecimal rate = body.get("annualRatePct") == null ? null : new BigDecimal(body.get("annualRatePct"));
        NoteRediscountRun run = service.create(companyId, LocalDate.parse(body.get("valuationDate")), rate,
                CurrentUser.get().userId());
        return runView(run);
    }

    @PostMapping("/runs/{id}/post")
    public Map<String, Object> post(@PathVariable Long id) {
        return runView(service.post(CurrentUser.get().companyId(), id, CurrentUser.get().userId()));
    }

    @PostMapping("/runs/{id}/reverse")
    public Map<String, Object> reverse(@PathVariable Long id) {
        return runView(service.reverse(CurrentUser.get().companyId(), id, CurrentUser.get().userId()));
    }

    private static Map<String, Object> runView(NoteRediscountRun r) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", r.getId());
        m.put("valuationDate", r.getValuationDate());
        m.put("annualRatePct", r.getAnnualRatePct());
        m.put("status", r.getStatus());
        m.put("totalReceivable", r.getTotalReceivable());
        m.put("totalPayable", r.getTotalPayable());
        m.put("postedEntryId", r.getPostedEntryId());
        m.put("reversalEntryId", r.getReversalEntryId());
        return m;
    }

    private static Map<String, Object> summarize(List<NoteRediscountLine> lines, Long runId) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("runId", runId);
        m.put("lines", lines.stream().map(l -> {
            Map<String, Object> x = new java.util.HashMap<>();
            x.put("checkNoteId", l.getCheckNoteId());
            x.put("direction", l.getDirection());
            x.put("referenceLabel", l.getReferenceLabel());
            x.put("nominalAmount", l.getNominalAmount());
            x.put("daysToMaturity", l.getDaysToMaturity());
            x.put("rediscountAmount", l.getRediscountAmount());
            return x;
        }).toList());
        m.put("totalReceivable", lines.stream().filter(l -> "ALINAN".equals(l.getDirection()))
                .map(NoteRediscountLine::getRediscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        m.put("totalPayable", lines.stream().filter(l -> "VERILEN".equals(l.getDirection()))
                .map(NoteRediscountLine::getRediscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        return m;
    }
}
