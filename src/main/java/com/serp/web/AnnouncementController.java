package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.AnnouncementService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Şirket kullanıcısının o an görmesi gereken duyurular ve bakım pencereleri. */
@RestController
public class AnnouncementController {

    private final AnnouncementService announcementService;

    public AnnouncementController(AnnouncementService announcementService) {
        this.announcementService = announcementService;
    }

    @GetMapping("/api/announcements/active")
    public List<AnnouncementService.Announcement> active() {
        Long companyId = CurrentUser.get().companyId();
        return companyId == null ? List.of() : announcementService.active(companyId);
    }
}
