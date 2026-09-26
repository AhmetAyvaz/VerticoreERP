package com.serp.service;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Kural tabanlı şirket sağlık skoru (0-100): giriş sıklığı (%40), modül benimseme genişliği (%30), aktif koltuk oranı (%30).
 * Son 30 gün. Bantlar: ≥70 SAĞLIKLI, 40-69 RİSKLİ, &lt;40 KRİTİK.
 */
@Service
public class CompanyHealthService {

    public record Factor(String name, int weight, int score, String detail) {}

    public record Note(Long id, String note, Long createdBy, java.time.LocalDateTime createdAt) {}

    public record Health(int score, String band, List<Factor> factors) {}

    private static final int ACTIVE_DAYS_TARGET = 15; // 30 günde bu kadar farklı gün giriş = tam puan

    private final JdbcTemplate jdbc;
    private final CompanyEntitlementService entitlementService;

    public CompanyHealthService(JdbcTemplate jdbc, CompanyEntitlementService entitlementService) {
        this.jdbc = jdbc;
        this.entitlementService = entitlementService;
    }

    public Health health(Long companyId) {
        Integer activeDays = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT created_at::date) FROM user_sessions WHERE company_id = ? AND created_at >= now() - interval '30 days'",
                Integer.class, companyId);
        int loginScore = Math.min(100, 100 * (activeDays == null ? 0 : activeDays) / ACTIVE_DAYS_TARGET);

        long enabledModules = entitlementService.modules(companyId).values().stream().filter(Boolean::booleanValue).count();
        Integer usedModules = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT split_part(route, '/', 2)) FROM screen_visits WHERE company_id = ? AND visited_at >= now() - interval '30 days'",
                Integer.class, companyId);
        int adoptionScore = enabledModules == 0 ? 0 : (int) Math.min(100, 100L * (usedModules == null ? 0 : usedModules) / enabledModules);

        Integer members = jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_company_memberships WHERE company_id = ? AND is_active = TRUE", Integer.class, companyId);
        Integer activeUsers = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT user_id) FROM user_sessions WHERE company_id = ? AND created_at >= now() - interval '30 days'",
                Integer.class, companyId);
        int seatScore = members == null || members == 0 ? 0 : Math.min(100, 100 * (activeUsers == null ? 0 : activeUsers) / members);

        int total = (loginScore * 40 + adoptionScore * 30 + seatScore * 30) / 100;
        String band = total >= 70 ? "SAĞLIKLI" : total >= 40 ? "RİSKLİ" : "KRİTİK";
        return new Health(total, band, List.of(
                new Factor("Giriş sıklığı", 40, loginScore, (activeDays == null ? 0 : activeDays) + " farklı günde giriş (hedef " + ACTIVE_DAYS_TARGET + ")"),
                new Factor("Modül benimseme", 30, adoptionScore, (usedModules == null ? 0 : usedModules) + " modül kullanıldı / " + enabledModules + " açık"),
                new Factor("Aktif koltuk", 30, seatScore, (activeUsers == null ? 0 : activeUsers) + " aktif / " + (members == null ? 0 : members) + " kullanıcı")));
    }

    public List<Note> notes(Long companyId) {
        return jdbc.query("SELECT id, note, created_by, created_at FROM company_notes WHERE company_id = ? ORDER BY created_at DESC, id DESC LIMIT 100",
                (rs, n) -> new Note(rs.getLong(1), rs.getString(2), (Long) rs.getObject(3), rs.getTimestamp(4).toLocalDateTime()), companyId);
    }

    public void addNote(Long companyId, String note, Long actorId) {
        if (note == null || note.isBlank() || note.length() > 1000) {
            throw new BusinessRuleViolationException("Not 1-1000 karakter olmalıdır.");
        }
        jdbc.update("INSERT INTO company_notes (company_id, note, created_by) VALUES (?, ?, ?)", companyId, note.trim(), actorId);
    }

    public void setSegment(Long companyId, String segment) {
        String v = segment == null || segment.isBlank() ? null : segment.trim();
        if (v != null && v.length() > 30) {
            throw new BusinessRuleViolationException("Segment en fazla 30 karakter olmalıdır.");
        }
        jdbc.update("UPDATE companies SET segment = ? WHERE id = ?", v, companyId);
    }

    public String segment(Long companyId) {
        return jdbc.query("SELECT segment FROM companies WHERE id = ?", rs -> rs.next() ? rs.getString(1) : null, companyId);
    }
}
