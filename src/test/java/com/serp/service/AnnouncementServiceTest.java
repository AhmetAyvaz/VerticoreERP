package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Duyuru hedefleme: tümü / şirket / segment; süresi dolan görünmez; geçersiz pencere reddedilir. */
@SpringBootTest
@Transactional
class AnnouncementServiceTest {

    @Autowired AnnouncementService service;
    @Autowired CompanyHealthService health;

    @Test
    void targetingAndWindow() {
        LocalDateTime now = LocalDateTime.now();
        health.setSegment(1L, "TEST_SEGMENT");
        service.create("Genel", "Herkese", "INFO", "ALL", null, now.minusHours(1), now.plusHours(1), null);
        service.create("Şirket 1", "Yalnız 1", "MAINTENANCE", "COMPANY", "1", now.minusHours(1), now.plusHours(1), null);
        service.create("Segment", "Segmente", "INFO", "SEGMENT", "TEST_SEGMENT", now.minusHours(1), now.plusHours(1), null);
        service.create("Başka şirket", "Görünmez", "INFO", "COMPANY", "999999", now.minusHours(1), now.plusHours(1), null);
        service.create("Süresi dolmuş", "Görünmez", "INFO", "ALL", null, now.minusDays(2), now.minusDays(1), null);

        var titles = service.active(1L).stream().map(AnnouncementService.Announcement::title).toList();
        assertTrue(titles.containsAll(java.util.List.of("Genel", "Şirket 1", "Segment")));
        assertEquals(false, titles.contains("Başka şirket"));
        assertEquals(false, titles.contains("Süresi dolmuş"));
    }

    @Test
    void endMustBeAfterStart() {
        LocalDateTime now = LocalDateTime.now();
        assertThrows(BusinessRuleViolationException.class,
                () -> service.create("x", "y", "INFO", "ALL", null, now, now.minusMinutes(1), null));
    }
}
