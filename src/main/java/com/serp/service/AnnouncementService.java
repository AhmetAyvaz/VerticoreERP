package com.serp.service;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Platform duyuruları ve planlı bakım pencereleri: tümüne, tek şirkete ya da segmente hedeflenir. */
@Service
public class AnnouncementService {

    public record Announcement(Long id, String title, String body, String kind, String targetType, String targetValue,
            LocalDateTime startsAt, LocalDateTime endsAt) {}

    private static final List<String> KINDS = List.of("INFO", "MAINTENANCE");
    private static final List<String> TARGETS = List.of("ALL", "COMPANY", "SEGMENT");

    private final JdbcTemplate jdbc;

    public AnnouncementService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Announcement> all() {
        return jdbc.query("SELECT id, title, body, kind, target_type, target_value, starts_at, ends_at FROM platform_announcements "
                + "ORDER BY starts_at DESC LIMIT 200", (rs, i) -> map(rs));
    }

    /** Şu an geçerli ve bu şirkete (id / segment) yönelik duyurular. */
    public List<Announcement> active(Long companyId) {
        return jdbc.query("SELECT a.id, a.title, a.body, a.kind, a.target_type, a.target_value, a.starts_at, a.ends_at "
                        + "FROM platform_announcements a WHERE now() BETWEEN a.starts_at AND a.ends_at AND ("
                        + "a.target_type = 'ALL' OR (a.target_type = 'COMPANY' AND a.target_value = CAST(? AS VARCHAR)) "
                        + "OR (a.target_type = 'SEGMENT' AND a.target_value = (SELECT segment FROM companies WHERE id = ?))) "
                        + "ORDER BY a.kind DESC, a.starts_at",
                (rs, i) -> map(rs), companyId, companyId);
    }

    public void create(String title, String body, String kind, String targetType, String targetValue,
            LocalDateTime startsAt, LocalDateTime endsAt, Long actorId) {
        if (title == null || title.isBlank() || title.length() > 150 || body == null || body.isBlank() || body.length() > 1000) {
            throw new BusinessRuleViolationException("Başlık (≤150) ve metin (≤1000) zorunludur.");
        }
        if (!KINDS.contains(kind) || !TARGETS.contains(targetType)) {
            throw new BusinessRuleViolationException("Geçersiz duyuru türü veya hedef.");
        }
        if (!"ALL".equals(targetType) && (targetValue == null || targetValue.isBlank())) {
            throw new BusinessRuleViolationException("Hedef değeri (şirket no / segment) gerekli.");
        }
        if (startsAt == null || endsAt == null || !endsAt.isAfter(startsAt)) {
            throw new BusinessRuleViolationException("Bitiş, başlangıçtan sonra olmalıdır.");
        }
        jdbc.update("INSERT INTO platform_announcements (title, body, kind, target_type, target_value, starts_at, ends_at, created_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                title.trim(), body.trim(), kind, targetType, "ALL".equals(targetType) ? null : targetValue.trim(), startsAt, endsAt, actorId);
    }

    public void delete(Long id) {
        jdbc.update("DELETE FROM platform_announcements WHERE id = ?", id);
    }

    private static Announcement map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Announcement(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getTimestamp(7).toLocalDateTime(), rs.getTimestamp(8).toLocalDateTime());
    }
}
