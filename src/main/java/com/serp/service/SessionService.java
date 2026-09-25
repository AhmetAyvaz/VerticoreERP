package com.serp.service;

import com.serp.domain.user.UserSession;
import com.serp.repository.UserSessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C/9.E - GÖREV bölüm 9.E sınıf yorumu (UserSession.java).
 */
@Service
public class SessionService {

    private final UserSessionRepository userSessionRepository;

    public SessionService(UserSessionRepository userSessionRepository) {
        this.userSessionRepository = userSessionRepository;
    }

    @Transactional
    public UserSession open(Long userId, String ipAddress, String userAgent) {
        return open(userId, null, ipAddress, userAgent);
    }

    /** Çoklu şirket: oturum hangi şirkete ait (şirket seçilmeden önceki oturumda null). */
    @Transactional
    public UserSession open(Long userId, Long companyId, String ipAddress, String userAgent) {
        UserSession session = new UserSession();
        session.setCompanyId(companyId);
        session.setUserId(userId);
        session.setIpAddress(ipAddress);
        session.setUserAgent(userAgent);
        session.setDeviceLabel(describeDevice(userAgent));
        session.setCreatedAt(LocalDateTime.now());
        session.setLastSeenAt(LocalDateTime.now());
        return userSessionRepository.save(session);
    }

    /** bkz. GÖREV bölüm 9.C "Eşzamanlı Oturum Kontrolü" - limit aşılırsa EN ESKİ açık
     * oturum(lar) otomatik kapatılır (yeni girişi ENGELLEMEZ - "en eskiyi at" politikası,
     * kullanıcıyı beklenmedik bir 403 ile karşılamamak için bilinçli tercih). */
    @Transactional
    public void enforceConcurrentLimit(Long userId, int limit) {
        // bkz. test.md SEC-07 - SEC_CONCURRENT_SESSION_LIMIT <= 0 => SINIRSIZ (enforcement yok).
        // Pozitif değer: en eski oturumlar bu sayıya inene dek CONCURRENT_LIMIT ile iptal edilir.
        if (limit <= 0) return;
        List<UserSession> open = userSessionRepository.findByUserIdAndRevokedAtIsNull(userId);
        if (open.size() <= limit) return;
        open.stream()
                .sorted((a, b) -> a.getCreatedAt().compareTo(b.getCreatedAt()))
                .limit((long) open.size() - limit)
                .forEach(s -> revoke(s.getId(), "CONCURRENT_LIMIT"));
    }

    @Transactional
    public void touch(Long sessionId) {
        userSessionRepository.findById(sessionId).ifPresent(s -> {
            s.setLastSeenAt(LocalDateTime.now());
            userSessionRepository.save(s);
        });
    }

    @Transactional
    public void revoke(Long sessionId, String reason) {
        userSessionRepository.findById(sessionId).ifPresent(s -> {
            s.setRevokedAt(LocalDateTime.now());
            s.setRevokedReason(reason);
            userSessionRepository.save(s);
        });
    }

    /** GÖREV bölüm 9.E "Diğer Tüm Cihazlardaki Oturumları Kapat" - `keepSessionId` (mevcut
     * oturum) HARİÇ kullanıcının tüm açık oturumları kapatılır. */
    @Transactional
    public int revokeAllExcept(Long userId, Long keepSessionId) {
        List<UserSession> open = userSessionRepository.findByUserIdAndRevokedAtIsNull(userId);
        int count = 0;
        for (UserSession s : open) {
            if (!s.getId().equals(keepSessionId)) {
                revoke(s.getId(), "USER_LOGOUT_OTHERS");
                count++;
            }
        }
        return count;
    }

    public boolean isValid(Long sessionId) {
        return userSessionRepository.findByIdAndRevokedAtIsNull(sessionId).isPresent();
    }

    public List<UserSession> listForUser(Long userId) {
        return userSessionRepository.findByUserIdOrderByLastSeenAtDesc(userId);
    }

    /** bkz. GÖREV bölüm 9.E "Aktif Cihazlar & Oturumlar - Tarayıcı/Cihaz" - dış bir
     * User-Agent parsing kütüphanesi EKLENMEDEN (bilinçli kapsam kararı) User-Agent
     * başlığından kaba bir tarayıcı/işletim sistemi etiketi türetilir. */
    private String describeDevice(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) return "Bilinmeyen Cihaz";
        String ua = userAgent.toLowerCase();
        String os = ua.contains("windows")
                ? "Windows"
                : ua.contains("mac os") || ua.contains("macintosh")
                        ? "macOS"
                        : ua.contains("android")
                                ? "Android"
                                : ua.contains("iphone") || ua.contains("ipad")
                                        ? "iOS"
                                        : ua.contains("linux") ? "Linux" : "Bilinmeyen İşletim Sistemi";
        String browser = ua.contains("edg/")
                ? "Edge"
                : ua.contains("chrome/")
                        ? "Chrome"
                        : ua.contains("firefox/") ? "Firefox" : ua.contains("safari/") ? "Safari" : "Bilinmeyen Tarayıcı";
        return browser + " · " + os;
    }
}
