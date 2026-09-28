package com.serp.web;

import com.serp.domain.accounting.DepreciationScheduleEntry;
import com.serp.domain.accounting.FixedAsset;
import com.serp.security.CurrentUser;
import com.serp.service.DepreciationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008 / TC-EKRAN-008]) - Duran Varlık kartları +
 * Amortisman Tablosu + Dönem Sonu Amortisman Fişi. */
@RestController
@RequestMapping("/api/accounting/fixed-assets")
public class FixedAssetController {

    private final DepreciationService depreciationService;
    private final com.serp.service.DocumentNumberGenerator documentNumberGenerator;

    public FixedAssetController(DepreciationService depreciationService, com.serp.service.DocumentNumberGenerator documentNumberGenerator) {
        this.depreciationService = depreciationService;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        Long companyId = CurrentUser.get().companyId();
        return depreciationService.list(companyId).stream().map(FixedAssetController::view).toList();
    }

    @GetMapping("/{id}/schedule")
    public List<Map<String, Object>> schedule(@PathVariable Long id) {
        return depreciationService.schedule(id).stream().map(FixedAssetController::scheduleView).toList();
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, Object> b) {
        return save(new FixedAsset(), b);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        FixedAsset a = depreciationService.list(companyId).stream().filter(x -> x.getId().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Demirbaş bulunamadı: id=" + id));
        return save(a, b);
    }

    @PostMapping("/{id}/dispose")
    public Map<String, Object> dispose(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate date = b != null && b.get("disposalDate") != null ? LocalDate.parse(String.valueOf(b.get("disposalDate"))) : LocalDate.now();
        BigDecimal proceeds = b != null && b.get("proceeds") != null ? new BigDecimal(String.valueOf(b.get("proceeds"))) : BigDecimal.ZERO;
        String collAcc = b != null && b.get("collectionAccount") != null ? String.valueOf(b.get("collectionAccount")) : "100.01";
        return view(depreciationService.dispose(companyId, id, date, proceeds, collAcc, CurrentUser.get().userId()));
    }

    @PostMapping("/{id}/revalue")
    public Map<String, Object> revalue(@PathVariable Long id, @RequestBody Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        BigDecimal rate = new BigDecimal(String.valueOf(b.get("ratePercent")));
        LocalDate date = b.get("date") != null ? LocalDate.parse(String.valueOf(b.get("date"))) : LocalDate.now();
        return view(depreciationService.revalue(companyId, id, rate, date, CurrentUser.get().userId()));
    }

    /** Bir dönemin tüm duran varlık amortismanını tek yevmiye fişine aktarır. */
    @PostMapping("/depreciation-run")
    public Map<String, Object> run(@RequestBody Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        int year = Integer.parseInt(String.valueOf(b.get("year")));
        int month = Integer.parseInt(String.valueOf(b.get("month")));
        var entry = depreciationService.postPeriod(companyId, year, month, CurrentUser.get().userId());
        return Map.of("journalEntryId", entry.getId(), "entryNumber", entry.getEntryNumber() == null ? "" : entry.getEntryNumber());
    }

    private Map<String, Object> save(FixedAsset a, Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        String code = str(b, "assetCode");
        if (code == null || code.isBlank()) { // boşsa mevcut kod korunur, yeni kayıtta numaratörden üretilir
            code = a.getAssetCode() != null ? a.getAssetCode()
                    : documentNumberGenerator.generate(companyId, com.serp.domain.parameter.NumeratorObjectType.FIXED_ASSET, null, "DMR", "FIXED_ASSET");
        }
        a.setAssetCode(code);
        a.setName(str(b, "name"));
        a.setCategory(str(b, "category"));
        a.setAcquisitionDate(LocalDate.parse(str(b, "acquisitionDate")));
        a.setAcquisitionCost(dec(b, "acquisitionCost"));
        a.setSalvageValue(b.get("salvageValue") == null ? BigDecimal.ZERO : dec(b, "salvageValue"));
        a.setUsefulLifeYears(Integer.parseInt(String.valueOf(b.get("usefulLifeYears"))));
        a.setMethod(b.get("method") == null ? "STRAIGHT_LINE" : str(b, "method"));
        a.setDecliningRate(b.get("decliningRate") == null ? null : dec(b, "decliningRate"));
        a.setProRataFirstYear(Boolean.parseBoolean(String.valueOf(b.getOrDefault("proRataFirstYear", false))));
        if (b.get("depreciationBasis") != null) a.setDepreciationBasis(str(b, "depreciationBasis"));
        if (b.get("assetAccount") != null) a.setAssetAccount(str(b, "assetAccount"));
        if (b.get("accumDeprAccount") != null) a.setAccumDeprAccount(str(b, "accumDeprAccount"));
        if (b.get("expenseAccount") != null) a.setExpenseAccount(str(b, "expenseAccount"));
        return view(depreciationService.save(companyId, CurrentUser.get().userId(), a));
    }

    private static Map<String, Object> view(FixedAsset a) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", a.getId());
        m.put("assetCode", a.getAssetCode());
        m.put("name", a.getName());
        m.put("category", a.getCategory());
        m.put("acquisitionDate", a.getAcquisitionDate());
        m.put("acquisitionCost", a.getAcquisitionCost());
        m.put("salvageValue", a.getSalvageValue());
        m.put("usefulLifeYears", a.getUsefulLifeYears());
        m.put("method", a.getMethod());
        m.put("decliningRate", a.getDecliningRate());
        m.put("proRataFirstYear", a.getProRataFirstYear());
        m.put("depreciationBasis", a.getDepreciationBasis());
        m.put("assetAccount", a.getAssetAccount());
        m.put("accumDeprAccount", a.getAccumDeprAccount());
        m.put("expenseAccount", a.getExpenseAccount());
        m.put("accumulatedDepreciation", a.getAccumulatedDepreciation());
        m.put("bookValue", a.getAcquisitionCost().subtract(a.getAccumulatedDepreciation() == null ? BigDecimal.ZERO : a.getAccumulatedDepreciation()));
        m.put("status", a.getStatus());
        m.put("disposalDate", a.getDisposalDate());
        return m;
    }

    private static Map<String, Object> scheduleView(DepreciationScheduleEntry e) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("periodYear", e.getPeriodYear());
        m.put("periodMonth", e.getPeriodMonth());
        m.put("depreciationAmount", e.getDepreciationAmount());
        m.put("accumulatedAfter", e.getAccumulatedAfter());
        m.put("bookValueAfter", e.getBookValueAfter());
        m.put("posted", e.getPosted());
        m.put("journalEntryId", e.getJournalEntryId());
        return m;
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v == null || String.valueOf(v).isBlank() ? null : String.valueOf(v).trim();
    }

    private static BigDecimal dec(Map<String, Object> b, String k) {
        return new BigDecimal(String.valueOf(b.get(k)));
    }
}
