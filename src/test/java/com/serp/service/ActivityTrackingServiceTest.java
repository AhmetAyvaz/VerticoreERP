package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Ekran ziyareti: rota normalleşir, süre sınırlanır, adlar varsayılan maskeli; ad açılınca gerçek kullanıcı adı görünür. */
@SpringBootTest
@Transactional
class ActivityTrackingServiceTest {

    @Autowired ActivityTrackingService service;
    @Autowired JdbcTemplate jdbc;

    @Test
    void visitsAreNormalizedCappedAndMasked() {
        Long userId = jdbc.queryForObject("SELECT user_id FROM user_company_memberships WHERE company_id = 1 AND is_active = TRUE LIMIT 1", Long.class);

        service.recordVisit(1L, userId, "/sales/invoices/123/edit?x=1", 99_999);
        service.recordVisit(1L, userId, "gecersiz", 10); // "/" ile başlamayan rota kaydedilmez

        var masked = service.summary(1L, 7, false);
        var screen = masked.screens().stream().filter(s -> s.route().equals("/sales/invoices/:id/edit")).findFirst().orElseThrow();
        assertEquals(3600, screen.totalSeconds());
        assertTrue(masked.users().stream().allMatch(u -> u.label().startsWith("Kullanıcı ") && u.userId() == null));
        assertTrue(masked.screens().stream().noneMatch(s -> s.route().equals("gecersiz")));

        var revealed = service.summary(1L, 7, true);
        assertTrue(revealed.users().stream().noneMatch(u -> u.label().startsWith("Kullanıcı ")));
    }
}
