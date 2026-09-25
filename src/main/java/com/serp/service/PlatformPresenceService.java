package com.serp.service;

import com.serp.domain.user.UserSession;
import com.serp.repository.UserSessionRepository;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kullanıcı aktiflik durumu (Platform panosu): tarayıcı düzenli olarak "buradayım" (heartbeat) gönderir; {@code active=true}
 * yalnızca sekme öndeyken ve son bir dakikada fare/klavye kullanıldıysa gelir. Durumlar:
 * <ul>
 *   <li><b>AKTİF</b> — son {@code activeMinutes} dakikada gerçek etkileşim var</li>
 *   <li><b>PASİF</b> — açık oturumu var ama {@code activeMinutes}–{@code passiveMinutes} dakikadır hareketsiz (uygulama arka planda)</li>
 *   <li><b>KULLANMIYOR</b> — açık oturum yok ya da {@code passiveMinutes} dakikadan uzun süredir etkileşim yok</li>
 * </ul>
 */
@Service
public class PlatformPresenceService {

    public enum State { ACTIVE, PASSIVE, IDLE }

    private final UserSessionRepository sessionRepository;
    private final int activeMinutes;
    private final int passiveMinutes;

    public PlatformPresenceService(UserSessionRepository sessionRepository,
            @Value("${serp.presence.active-minutes:2}") int activeMinutes,
            @Value("${serp.presence.passive-minutes:30}") int passiveMinutes) {
        this.sessionRepository = sessionRepository;
        this.activeMinutes = activeMinutes;
        this.passiveMinutes = passiveMinutes;
    }

    /** Tarayıcının heartbeat'i: oturumun görülme zamanı, etkileşim varsa etkileşim zamanı güncellenir. */
    @Transactional
    public void heartbeat(Long sessionId, boolean active) {
        if (sessionId == null) {
            return;
        }
        sessionRepository.findByIdAndRevokedAtIsNull(sessionId).ifPresent(s -> {
            LocalDateTime now = LocalDateTime.now();
            s.setLastSeenAt(now);
            if (active) {
                s.setLastActivityAt(now);
            }
            sessionRepository.save(s);
        });
    }

    /** Bir kullanıcının, verilen şirketteki açık oturumlarından hesaplanan durumu. */
    public State stateOf(List<UserSession> openSessionsOfCompany, LocalDateTime now) {
        Optional<LocalDateTime> lastActivity = openSessionsOfCompany.stream()
                .map(s -> s.getLastActivityAt() != null ? s.getLastActivityAt() : s.getCreatedAt())
                .filter(java.util.Objects::nonNull)
                .max(Comparator.naturalOrder());
        if (lastActivity.isEmpty()) {
            return State.IDLE;
        }
        long minutes = java.time.Duration.between(lastActivity.get(), now).toMinutes();
        if (minutes < activeMinutes) {
            return State.ACTIVE;
        }
        return minutes < passiveMinutes ? State.PASSIVE : State.IDLE;
    }
}
