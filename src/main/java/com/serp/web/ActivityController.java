package com.serp.web;

import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.CurrentUser;
import com.serp.service.ActivityTrackingService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Tarayıcının ekran ziyareti süresini bildirdiği uç. Destek oturumundaki platform personeli şirket faaliyeti sayılmaz. */
@RestController
public class ActivityController {

    public record ScreenVisitRequest(String route, int seconds) {}

    private final ActivityTrackingService activityTrackingService;

    public ActivityController(ActivityTrackingService activityTrackingService) {
        this.activityTrackingService = activityTrackingService;
    }

    @PostMapping("/api/activity/screen-visit")
    public void screenVisit(@RequestBody ScreenVisitRequest request) {
        AuthenticatedPrincipal p = CurrentUser.get();
        if (p.support()) {
            return;
        }
        activityTrackingService.recordVisit(p.companyId(), p.userId(), request.route(), request.seconds());
    }
}
