package com.serp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kapatılmış şirketin kalıcı silinmesi ve silme sertifikası. Şirket satırı silinmeye çalışılır; yabancı anahtar ihlali
 * çıkarsa ihlal eden alt tablo, üst satırlara bağlı satırlarıyla önce silinir (isteğe bağlı özyineleme) - böylece tablo
 * sırası elle tutulmaz. Tüm işlem tek işlemdedir: bir adım başarısız olursa hiçbir şey silinmez.
 * Koşullar: durum CLOSED, dışa aktarma yapılmış, bekleme süresi dolmuş, unvan doğrulanmış.
 */
@Service
public class CompanyPurgeService {

    public record Certificate(Long id, Long companyId, String companyName, String taxNumber, String reason,
            java.time.LocalDateTime deletedAt, long totalRows, Map<String, Long> tableCounts, String sha256) {}

    private static final int MAX_DEPTH = 40;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JdbcTemplate jdbc;

    public CompanyPurgeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Ayrılış sürecini başlatır: dışa aktarma ve bekleme süresi sonrası silinebilir. */
    public void startOffboarding(Long companyId, int retentionDays) {
        String status = jdbc.query("SELECT status FROM companies WHERE id = ?", rs -> rs.next() ? rs.getString(1) : null, companyId);
        if (!"CLOSED".equals(status)) {
            throw new BusinessRuleViolationException("Ayrılış süreci yalnızca kapalı (CLOSED) şirket için başlatılır.");
        }
        if (retentionDays < 0 || retentionDays > 365) {
            throw new BusinessRuleViolationException("Bekleme süresi 0-365 gün olmalıdır.");
        }
        jdbc.update("UPDATE companies SET offboarding_started_at = now(), delete_after = ? WHERE id = ?",
                LocalDate.now().plusDays(retentionDays), companyId);
    }

    public void markExported(Long companyId) {
        jdbc.update("UPDATE companies SET export_done_at = now() WHERE id = ?", companyId);
    }

    @Transactional
    public Certificate purge(Long companyId, String confirmName, String reason, Long actorId) {
        if (reason == null || reason.trim().length() < 10) {
            throw new BusinessRuleViolationException("Silme gerekçesi en az 10 karakter olmalıdır.");
        }
        Map<String, Object> c = jdbc.queryForMap("SELECT name, tax_number, status, delete_after, export_done_at FROM companies WHERE id = ?", companyId);
        if (!"CLOSED".equals(c.get("status"))) {
            throw new BusinessRuleViolationException("Yalnızca kapalı (CLOSED) şirket silinebilir.");
        }
        if (c.get("export_done_at") == null) {
            throw new BusinessRuleViolationException("Silmeden önce şirket verisi dışa aktarılmalıdır.");
        }
        java.sql.Date after = (java.sql.Date) c.get("delete_after");
        if (after == null || after.toLocalDate().isAfter(LocalDate.now())) {
            throw new BusinessRuleViolationException("Bekleme süresi dolmadı (ayrılış süreci başlatılmalı ve süre beklenmeli).");
        }
        if (confirmName == null || !confirmName.equals(c.get("name"))) {
            throw new BusinessRuleViolationException("Şirket unvanı doğrulaması eşleşmiyor.");
        }

        // Başka şirkete de üye olan kullanıcılar silinmez; ana şirketleri o şirkete devredilir.
        jdbc.update("UPDATE users u SET company_id = (SELECT m.company_id FROM user_company_memberships m WHERE m.user_id = u.id "
                + "AND m.company_id <> ? AND m.is_active = TRUE ORDER BY m.company_id LIMIT 1) "
                + "WHERE u.company_id = ? AND EXISTS (SELECT 1 FROM user_company_memberships m WHERE m.user_id = u.id AND m.company_id <> ? AND m.is_active = TRUE)",
                companyId, companyId, companyId);

        Map<String, Long> counts = new LinkedHashMap<>();
        jdbc.execute((Connection con) -> {
            delete(con, "companies", "id = ?", companyId, counts, new HashSet<>(), 0);
            return null;
        });

        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        String json;
        try {
            json = MAPPER.writeValueAsString(counts);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        String sha = sha256(companyId + "|" + c.get("name") + "|" + json + "|" + LocalDate.now());
        Long id = jdbc.queryForObject("INSERT INTO company_deletion_certificates (company_id, company_name, tax_number, reason, deleted_by, total_rows, table_counts, sha256) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id",
                Long.class, companyId, c.get("name"), c.get("tax_number"), reason.trim(), actorId, total, json, sha);
        return certificates().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
    }

    public List<Certificate> certificates() {
        return jdbc.query("SELECT id, company_id, company_name, tax_number, reason, deleted_at, total_rows, table_counts, sha256 "
                        + "FROM company_deletion_certificates ORDER BY deleted_at DESC LIMIT 200",
                (rs, i) -> {
                    try {
                        Map<String, Long> counts = MAPPER.readValue(rs.getString(8),
                                new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Long>>() {});
                        return new Certificate(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                                rs.getTimestamp(6).toLocalDateTime(), rs.getLong(7), counts, rs.getString(9));
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                });
    }

    /** Tabloyu koşula göre siler; yabancı anahtar ihlalinde bağımlı alt tabloyu önce siler ve yeniden dener. */
    private void delete(Connection con, String table, String where, Long companyId, Map<String, Long> counts, Set<String> stack, int depth)
            throws SQLException {
        if (depth > MAX_DEPTH) {
            throw new BusinessRuleViolationException("Silme sırası çözülemedi (çok derin bağımlılık): " + table);
        }
        Set<String> tried = new HashSet<>();
        while (true) {
            Savepoint sp = con.setSavepoint();
            try (PreparedStatement ps = con.prepareStatement("DELETE FROM " + table + " WHERE " + where)) {
                for (int i = 1; i <= where.chars().filter(ch -> ch == '?').count(); i++) {
                    ps.setLong(i, companyId);
                }
                int n = ps.executeUpdate();
                if (n > 0) {
                    counts.merge(table, (long) n, Long::sum);
                }
                con.releaseSavepoint(sp);
                return;
            } catch (SQLException e) {
                con.rollback(sp);
                if (!"23503".equals(e.getSQLState())) {
                    throw e;
                }
                // İleti: update or delete on table "üst" violates foreign key constraint "kısıt" on table "alt" → ikinci tırnaklı ad kısıttır.
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"([^\"]+)\"").matcher(String.valueOf(e.getMessage()));
                m.find();
                if (!m.find()) {
                    throw e;
                }
                String constraint = m.group(1);
                Map<String, Object> fk = jdbc.queryForList(
                        "SELECT c.conrelid::regclass::text AS child, a.attname AS child_col, af.attname AS parent_col, array_length(c.conkey, 1) AS n "
                                + "FROM pg_constraint c JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1] "
                                + "JOIN pg_attribute af ON af.attrelid = c.confrelid AND af.attnum = c.confkey[1] "
                                + "WHERE c.conname = ? AND c.confrelid = ?::regclass", constraint, table)
                        .stream().findFirst().orElseThrow(() -> new BusinessRuleViolationException("Bağımlılık çözülemedi: " + constraint));
                String child = (String) fk.get("child");
                if (((Number) fk.get("n")).intValue() != 1 || !tried.add(constraint) || stack.contains(child + "<-" + table)) {
                    throw new BusinessRuleViolationException("Silme sırası çözülemedi: " + child + " → " + table);
                }
                stack.add(child + "<-" + table);
                delete(con, child, fk.get("child_col") + " IN (SELECT " + fk.get("parent_col") + " FROM " + table + " WHERE " + where + ")",
                        companyId, counts, stack, depth + 1);
                stack.remove(child + "<-" + table);
            }
        }
    }

    private static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
