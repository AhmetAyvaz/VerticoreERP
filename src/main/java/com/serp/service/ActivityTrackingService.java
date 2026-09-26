package com.serp.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Şirket faaliyet izleme: ekran ziyareti süresi + giriş/değişiklik özeti (platform ekibi için). Kişi adları varsayılan
 * olarak maskelidir ("Kullanıcı 1"); açmak gerekçeli ve denetimlidir (bkz. PlatformAdminController). Ziyaret kayıtları
 * {@link #RETENTION_DAYS} gün sonra silinir (KVKK: ölçülülük / saklama sınırı).
 */
@Service
public class ActivityTrackingService {

    public static final int RETENTION_DAYS = 365;
    private static final int MAX_SECONDS = 3600;

    public record UserActivity(Long userId, String label, LocalDateTime lastLoginAt, int sessions, long screenSeconds,
            int changes) {}

    public record ScreenActivity(String route, int visits, long totalSeconds, int users) {}

    public record ChangeEvent(LocalDateTime at, String user, String actionType, String module, String page, String message) {}

    public record Summary(int days, boolean revealed, List<UserActivity> users, List<ScreenActivity> screens,
            List<ChangeEvent> changes) {}

    private final JdbcTemplate jdbc;

    public ActivityTrackingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Rota normalleştirilir (sayısal segmentler :id olur); süre 0..3600 sn ile sınırlanır. */
    public void recordVisit(Long companyId, Long userId, String route, int seconds) {
        if (companyId == null || userId == null || route == null || seconds <= 0) {
            return;
        }
        String normalized = route.split("[?#]")[0].replaceAll("/\\d+", "/:id");
        if (normalized.length() > 120 || !normalized.startsWith("/")) {
            return;
        }
        jdbc.update("INSERT INTO screen_visits (company_id, user_id, route, seconds) VALUES (?, ?, ?, ?)",
                companyId, userId, normalized, Math.min(seconds, MAX_SECONDS));
    }

    public Summary summary(Long companyId, int days, boolean reveal) {
        int d = Math.max(1, Math.min(days, RETENTION_DAYS));
        LocalDateTime since = LocalDateTime.now().minusDays(d);

        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, long[]> agg = new LinkedHashMap<>(); // [sessions, screenSeconds, changes]
        Map<Long, LocalDateTime> lastLogin = new LinkedHashMap<>();
        jdbc.query("SELECT u.id, u.username, u.full_name FROM users u JOIN user_company_memberships m ON m.user_id = u.id "
                + "WHERE m.company_id = ? AND m.is_active = TRUE ORDER BY u.id", rs -> {
            names.put(rs.getLong(1), rs.getString(2) + (rs.getString(3) == null ? "" : " (" + rs.getString(3) + ")"));
            agg.put(rs.getLong(1), new long[3]);
        }, companyId);

        jdbc.query("SELECT user_id, COUNT(*), MAX(created_at) FROM user_sessions WHERE company_id = ? AND created_at >= ? GROUP BY user_id",
                rs -> {
                    long[] a = agg.get(rs.getLong(1));
                    if (a != null) {
                        a[0] = rs.getLong(2);
                        lastLogin.put(rs.getLong(1), rs.getTimestamp(3).toLocalDateTime());
                    }
                }, companyId, since);
        jdbc.query("SELECT user_id, COALESCE(SUM(seconds), 0) FROM screen_visits WHERE company_id = ? AND visited_at >= ? GROUP BY user_id",
                rs -> {
                    long[] a = agg.get(rs.getLong(1));
                    if (a != null) {
                        a[1] = rs.getLong(2);
                    }
                }, companyId, since);
        jdbc.query("SELECT created_by, COUNT(*) FROM audit_logs WHERE company_id = ? AND created_at >= ? AND created_by IS NOT NULL "
                        + "AND action_type IN ('CREATE','UPDATE','DELETE','CANCEL','APPROVE') GROUP BY created_by",
                rs -> {
                    long[] a = agg.get(rs.getLong(1));
                    if (a != null) {
                        a[2] = rs.getLong(2);
                    }
                }, companyId, since);

        Map<Long, String> labels = new LinkedHashMap<>();
        int n = 1;
        for (Long id : names.keySet()) {
            labels.put(id, reveal ? names.get(id) : "Kullanıcı " + n);
            n++;
        }
        List<UserActivity> users = new ArrayList<>();
        agg.forEach((id, a) -> users.add(new UserActivity(reveal ? id : null, labels.get(id), lastLogin.get(id), (int) a[0], a[1], (int) a[2])));

        List<ScreenActivity> screens = jdbc.query(
                "SELECT route, COUNT(*), SUM(seconds), COUNT(DISTINCT user_id) FROM screen_visits WHERE company_id = ? AND visited_at >= ? "
                        + "GROUP BY route ORDER BY SUM(seconds) DESC LIMIT 30",
                (rs, i) -> new ScreenActivity(rs.getString(1), rs.getInt(2), rs.getLong(3), rs.getInt(4)), companyId, since);

        List<ChangeEvent> changes = jdbc.query(
                "SELECT created_at, created_by, action_type, module, page, message FROM audit_logs WHERE company_id = ? AND created_at >= ? "
                        + "AND action_type IN ('CREATE','UPDATE','DELETE','CANCEL','APPROVE') ORDER BY created_at DESC LIMIT 50",
                (rs, i) -> {
                    Long uid = (Long) rs.getObject(2);
                    String msg = rs.getString(6);
                    return new ChangeEvent(rs.getTimestamp(1).toLocalDateTime(), uid == null ? "Sistem" : labels.getOrDefault(uid, "Diğer"),
                            rs.getString(3), rs.getString(4), rs.getString(5), msg != null && msg.length() > 200 ? msg.substring(0, 200) + "…" : msg);
                }, companyId, since);

        return new Summary(d, reveal, users, screens, changes);
    }

    @Scheduled(cron = "0 30 3 * * *")
    public int purgeExpired() {
        return jdbc.update("DELETE FROM screen_visits WHERE visited_at < ?", LocalDateTime.now().minusDays(RETENTION_DAYS));
    }
}
