package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.PosDayEndService;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 136 MODÜL 1 - Gün Sonu Yap ve Faturalandır (manuel tetikleme). */
@RestController
@RequestMapping("/api/pos/day-end")
public class PosDayEndController {

    private final PosDayEndService service;

    public PosDayEndController(PosDayEndService service) {
        this.service = service;
    }

    @GetMapping("/preview")
    public PosDayEndService.DayEndPreview preview(
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long registerId,
            @RequestParam(required = false) String date) {
        LocalDate d = date == null || date.isBlank() ? LocalDate.now() : LocalDate.parse(date);
        return service.preview(CurrentUser.get().companyId(), warehouseId, registerId, d);
    }

    @PostMapping
    public PosDayEndService.DayEndResult run(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> b = body == null ? Map.of() : body;
        Long warehouseId = b.get("warehouseId") == null ? null : Long.valueOf(String.valueOf(b.get("warehouseId")));
        Long registerId = b.get("registerId") == null ? null : Long.valueOf(String.valueOf(b.get("registerId")));
        LocalDate date = b.get("date") == null || String.valueOf(b.get("date")).isBlank()
                ? LocalDate.now() : LocalDate.parse(String.valueOf(b.get("date")));
        return service.run(CurrentUser.get().companyId(), warehouseId, registerId, date, CurrentUser.get().userId());
    }
}
