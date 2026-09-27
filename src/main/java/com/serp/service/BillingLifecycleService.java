package com.serp.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Abonelik durum makinesi: ACTIVE → PAST_DUE → GRACE → PAUSED → CANCELLED (her durumdan ACTIVE'e dönülebilir).
 * PAUSED şirketi askıya (SUSPENDED), CANCELLED kapatır (CLOSED); ACTIVE geri açar. Ek süre (GRACE) bitince günlük iş askıya alır.
 */
@Service
public class BillingLifecycleService {

    public static final List<String> STATES = List.of("ACTIVE", "PAST_DUE", "GRACE", "PAUSED", "CANCELLED");
    private static final int DEFAULT_GRACE_DAYS = 14;
    private static final Map<String, List<String>> NEXT = Map.of(
            "ACTIVE", List.of("PAST_DUE", "PAUSED", "CANCELLED"),
            "PAST_DUE", List.of("GRACE", "PAUSED", "CANCELLED", "ACTIVE"),
            "GRACE", List.of("PAUSED", "CANCELLED", "ACTIVE"),
            "PAUSED", List.of("CANCELLED", "ACTIVE"),
            "CANCELLED", List.of("ACTIVE"));

    public record BillingInfo(String status, LocalDateTime changedAt, LocalDate graceEndsAt, List<String> allowedNext) {}

    private final JdbcTemplate jdbc;

    public BillingLifecycleService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public BillingInfo info(Long companyId) {
        return jdbc.queryForObject("SELECT billing_status, billing_status_at, grace_ends_at FROM companies WHERE id = ?",
                (rs, i) -> new BillingInfo(rs.getString(1),
                        rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toLocalDateTime(),
                        rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate(), NEXT.get(rs.getString(1))),
                companyId);
    }

    @Transactional
    public BillingInfo change(Long companyId, String target, Integer graceDays) {
        String current = info(companyId).status();
        if (!STATES.contains(target) || !NEXT.getOrDefault(current, List.of()).contains(target)) {
            throw new BusinessRuleViolationException("Geçersiz abonelik geçişi: " + current + " → " + target);
        }
        LocalDate graceEnds = "GRACE".equals(target) ? LocalDate.now().plusDays(graceDays == null ? DEFAULT_GRACE_DAYS : Math.max(1, graceDays)) : null;
        jdbc.update("UPDATE companies SET billing_status = ?, billing_status_at = ?, grace_ends_at = ? WHERE id = ?",
                target, LocalDateTime.now(), graceEnds, companyId);
        switch (target) {
            case "PAUSED" -> setCompanyStatus(companyId, "SUSPENDED", "Abonelik ödemesi alınamadığı için hesap askıya alındı.");
            case "CANCELLED" -> setCompanyStatus(companyId, "CLOSED", "Abonelik iptal edildi.");
            case "ACTIVE" -> setCompanyStatus(companyId, "ACTIVE", null);
            default -> { }
        }
        return info(companyId);
    }

    /** Ek süresi biten şirketleri askıya alır. */
    @Scheduled(cron = "0 15 3 * * *")
    public int expireGrace() {
        List<Long> due = jdbc.queryForList("SELECT id FROM companies WHERE billing_status = 'GRACE' AND grace_ends_at < ?", Long.class, LocalDate.now());
        due.forEach(id -> change(id, "PAUSED", null));
        return due.size();
    }

    private void setCompanyStatus(Long companyId, String status, String reason) {
        // Askı/kapanış nedeni kullanıcıya gösterilir; ACTIVE'e dönüşte temizlenir.
        jdbc.update("UPDATE companies SET status = ?, suspended_reason = ? WHERE id = ?", status, reason, companyId);
    }

    /**
     * Şirketin {@code status}'ü "Durum & Paket" sekmesinden DOĞRUDAN değiştirildiğinde çağrılır - iki ayrı durum
     * makinesi (companies.status ve billing_status) birbirinden bağımsız kalıp çelişmesin diye (bkz. denetim
     * bulgusu: platform kullanıcısı bir sekmeden "Aktif" seçip diğer sekmedeki abonelik durumunu askıda unutabilir).
     * Katı geçiş kurallarını uygulamaz (bu zaten manuel bir platform kararıdır); yalnızca tutarlılığı korur.
     */
    public void syncFromLifecycleStatus(Long companyId, String newCompanyStatus) {
        String target = switch (newCompanyStatus) {
            case "ACTIVE", "TRIAL" -> "ACTIVE";
            case "SUSPENDED" -> "PAUSED";
            case "CLOSED" -> "CANCELLED";
            default -> null;
        };
        if (target == null) {
            return;
        }
        String current = info(companyId).status();
        if (!target.equals(current)) {
            jdbc.update("UPDATE companies SET billing_status = ?, billing_status_at = ?, grace_ends_at = NULL WHERE id = ?",
                    target, LocalDateTime.now(), companyId);
        }
    }
}
