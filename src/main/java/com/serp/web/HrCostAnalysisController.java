package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.HrCostAnalysisService;
import com.serp.web.dto.report.HrCostAnalysisResponseDto;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.D (Personel Maliyet &
 * Departman Analizi Raporu). */
@RestController
@RequestMapping("/api/hr/reports")
public class HrCostAnalysisController {

    private final HrCostAnalysisService hrCostAnalysisService;

    public HrCostAnalysisController(HrCostAnalysisService hrCostAnalysisService) {
        this.hrCostAnalysisService = hrCostAnalysisService;
    }

    @GetMapping("/cost-analysis")
    public HrCostAnalysisResponseDto costAnalysis(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveEnd = endDate == null ? LocalDate.now() : endDate;
        LocalDate effectiveStart = startDate == null ? effectiveEnd.minusMonths(2).withDayOfMonth(1) : startDate;
        return hrCostAnalysisService.analyze(companyId, effectiveStart, effectiveEnd);
    }
}
