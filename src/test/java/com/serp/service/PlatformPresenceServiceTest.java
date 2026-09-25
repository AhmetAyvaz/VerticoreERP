package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.user.UserSession;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Aktif / pasif / kullanmıyor ayrımı: 2 dk ve 30 dk eşikleri (kullanıcı kararı). */
class PlatformPresenceServiceTest {

    private final PlatformPresenceService service = new PlatformPresenceService(null, 2, 30);
    private final LocalDateTime now = LocalDateTime.of(2026, 9, 25, 12, 0);

    private UserSession session(LocalDateTime created, LocalDateTime lastActivity) {
        UserSession s = new UserSession();
        s.setCreatedAt(created);
        s.setLastActivityAt(lastActivity);
        return s;
    }

    @Test
    void noOpenSessionMeansNotUsing() {
        assertThat(service.stateOf(List.of(), now)).isEqualTo(PlatformPresenceService.State.IDLE);
    }

    @Test
    void recentInteractionIsActive() {
        var s = session(now.minusHours(3), now.minusSeconds(40));
        assertThat(service.stateOf(List.of(s), now)).isEqualTo(PlatformPresenceService.State.ACTIVE);
    }

    @Test
    void openSessionWithoutRecentInteractionIsPassive() {
        var s = session(now.minusHours(3), now.minusMinutes(10));
        assertThat(service.stateOf(List.of(s), now)).isEqualTo(PlatformPresenceService.State.PASSIVE);
    }

    @Test
    void longIdleSessionIsNotUsing() {
        var s = session(now.minusHours(9), now.minusMinutes(45));
        assertThat(service.stateOf(List.of(s), now)).isEqualTo(PlatformPresenceService.State.IDLE);
    }

    @Test
    void mostRecentSessionOfTheUserWins() {
        var old = session(now.minusHours(9), now.minusHours(2));
        var fresh = session(now.minusMinutes(20), now.minusSeconds(30));
        assertThat(service.stateOf(List.of(old, fresh), now)).isEqualTo(PlatformPresenceService.State.ACTIVE);
    }

    @Test
    void sessionWithoutHeartbeatFallsBackToLoginTime() {
        var s = session(now.minusMinutes(1), null);
        assertThat(service.stateOf(List.of(s), now)).isEqualTo(PlatformPresenceService.State.ACTIVE);
    }
}
