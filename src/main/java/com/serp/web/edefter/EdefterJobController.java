package com.serp.web.edefter;

import com.serp.security.CurrentUser;
import com.serp.service.edefter.EdefterJobService;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS madde 127 FAZ 2 - spec §48, §51. Ağır işlem durum takibi.
 * {@code /api/v1/edefter/**} → RbacGuardInterceptor'da EDEFTER modülü (GET → VIEW, DELETE → EDIT).
 */
@RestController
@RequestMapping("/api/v1/edefter")
public class EdefterJobController {

    private final EdefterJobService jobService;

    public EdefterJobController(EdefterJobService jobService) {
        this.jobService = jobService;
    }

    /** spec §51 - Job Status. */
    @GetMapping("/jobs/{jobId}")
    public EdefterJobDto get(@PathVariable String jobId) {
        return EdefterJobDto.of(jobService.get(jobId, CurrentUser.get().companyId()));
    }

    @GetMapping("/jobs")
    public List<EdefterJobDto> listForPeriod(@RequestParam Long periodId) {
        return jobService.listForPeriod(CurrentUser.get().companyId(), periodId).stream()
                .map(EdefterJobDto::of).toList();
    }

    /** Yalnızca QUEUED durumundaki iş iptal edilebilir. */
    @DeleteMapping("/jobs/{jobId}")
    public EdefterJobDto cancel(@PathVariable String jobId) {
        var u = CurrentUser.get();
        return EdefterJobDto.of(jobService.cancel(jobId, u.companyId(), u.userId()));
    }
}
