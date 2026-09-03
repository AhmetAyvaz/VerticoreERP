package com.serp.web;

import com.serp.domain.accounting.FxRevaluationLine;
import com.serp.domain.accounting.FxRevaluationRun;
import com.serp.security.CurrentUser;
import com.serp.service.FxDifferenceInvoiceService;
import com.serp.service.FxRevaluationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - Dönem Sonu Kur Değerleme (VUK 280) ekranı. */
@RestController
@RequestMapping("/api/accounting/fx-revaluation")
public class FxRevaluationController {

    private final FxRevaluationService service;
    private final FxDifferenceInvoiceService fxDifferenceInvoiceService;

    public FxRevaluationController(FxRevaluationService service, FxDifferenceInvoiceService fxDifferenceInvoiceService) {
        this.service = service;
        this.fxDifferenceInvoiceService = fxDifferenceInvoiceService;
    }

    /** bkz. [TC-DOVIZ-004] - dövizli fatura farklı kurla kapandığında KDV'li kur farkı faturası
     * taslağı üretir. body: {sourceInvoiceId, partyType: CUSTOMER|SUPPLIER, differenceTl}. */
    @PostMapping("/fx-diff-invoice")
    public FxDifferenceInvoiceService.Result fxDiffInvoice(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        Long sourceId = Long.valueOf(String.valueOf(body.get("sourceInvoiceId")));
        BigDecimal diff = new BigDecimal(String.valueOf(body.get("differenceTl")));
        boolean sales = !"SUPPLIER".equalsIgnoreCase(String.valueOf(body.get("partyType")));
        return sales
                ? fxDifferenceInvoiceService.createSalesFxDifference(companyId, sourceId, diff, userId)
                : fxDifferenceInvoiceService.createPurchaseFxDifference(companyId, sourceId, diff, userId);
    }

    @GetMapping("/preview")
    public Map<String, Object> preview(@RequestParam String valuationDate) {
        Long companyId = CurrentUser.get().companyId();
        List<FxRevaluationLine> lines = service.preview(companyId, LocalDate.parse(valuationDate));
        return summarize(lines, null);
    }

    @GetMapping("/runs")
    public List<Map<String, Object>> runs() {
        Long companyId = CurrentUser.get().companyId();
        return service.listRuns(companyId).stream().map(FxRevaluationController::runView).toList();
    }

    @GetMapping("/runs/{id}")
    public Map<String, Object> runDetail(@PathVariable Long id) {
        List<FxRevaluationLine> lines = service.linesOf(id);
        return summarize(lines, id);
    }

    @PostMapping("/runs")
    public Map<String, Object> create(@RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        FxRevaluationRun run = service.create(companyId, LocalDate.parse(body.get("valuationDate")), CurrentUser.get().userId());
        return runView(run);
    }

    @PostMapping("/runs/{id}/post")
    public Map<String, Object> post(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return runView(service.post(companyId, id, CurrentUser.get().userId()));
    }

    @PostMapping("/runs/{id}/reverse")
    public Map<String, Object> reverse(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return runView(service.reverse(companyId, id, CurrentUser.get().userId()));
    }

    private static Map<String, Object> runView(FxRevaluationRun r) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", r.getId());
        m.put("valuationDate", r.getValuationDate());
        m.put("status", r.getStatus());
        m.put("totalGain", r.getTotalGain());
        m.put("totalLoss", r.getTotalLoss());
        m.put("postedJournalEntryId", r.getPostedJournalEntryId());
        m.put("reversalJournalEntryId", r.getReversalJournalEntryId());
        return m;
    }

    private static Map<String, Object> summarize(List<FxRevaluationLine> lines, Long runId) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("runId", runId);
        m.put("lines", lines.stream().map(l -> {
            Map<String, Object> x = new java.util.HashMap<>();
            x.put("scope", l.getScope());
            x.put("referenceId", l.getReferenceId());
            x.put("referenceLabel", l.getReferenceLabel());
            x.put("partyAccount", l.getPartyAccount());
            x.put("currency", l.getCurrency());
            x.put("foreignAmount", l.getForeignAmount());
            x.put("bookedRate", l.getBookedRate());
            x.put("valuationRate", l.getValuationRate());
            x.put("bookedTry", l.getBookedTry());
            x.put("valuationTry", l.getValuationTry());
            x.put("difference", l.getDifference());
            x.put("isGain", l.getIsGain());
            return x;
        }).toList());
        m.put("totalGain", lines.stream().filter(l -> Boolean.TRUE.equals(l.getIsGain()))
                .map(l -> l.getDifference().abs()).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
        m.put("totalLoss", lines.stream().filter(l -> !Boolean.TRUE.equals(l.getIsGain()))
                .map(l -> l.getDifference().abs()).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
        return m;
    }
}
