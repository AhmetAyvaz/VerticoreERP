package com.serp.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Şirket paketi: hangi modüllerin (SALES, PURCHASE, INVENTORY, WMS, PRICING, FINANCE, ACCOUNTING, EDEFTER, HR ...) kapalı olduğu.
 * Satır yoksa modül açıktır. Menü ve API erişimi bu bilgiyle daraltılır; SYSTEM ve USERS hiçbir zaman kapatılamaz (yönetici kilitlenmesi).
 */
@Service
public class CompanyEntitlementService {

    public static final List<String> ALL_MODULES = List.of(
            "SALES", "PURCHASE", "INVENTORY", "WMS", "PRICING", "FINANCE", "ACCOUNTING", "EDEFTER", "HR");
    private static final long TTL_MS = 30_000;

    private record Cached(Set<String> disabled, long at) {}

    public record ScreenInfo(String key, String module, String label, boolean enabled) {}

    public record PlanInfo(String code, String name, String description, List<String> modules) {}

    public record ChangeLogEntry(String kind, String target, String oldValue, String newValue, Long changedBy, java.time.LocalDateTime changedAt) {}

    private final JdbcTemplate jdbc;
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();
    private final Map<Long, Cached> screenCache = new ConcurrentHashMap<>();

    public CompanyEntitlementService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Kapalı modül anahtarları (kısa süreli önbellek). */
    public Set<String> disabledModules(Long companyId) {
        if (companyId == null) {
            return Set.of();
        }
        Cached c = cache.get(companyId);
        if (c != null && System.currentTimeMillis() - c.at() < TTL_MS) {
            return c.disabled();
        }
        Set<String> disabled = jdbc.queryForList(
                        "SELECT module_key FROM company_module_entitlements WHERE company_id = ? AND enabled = FALSE",
                        String.class, companyId)
                .stream().collect(Collectors.toUnmodifiableSet());
        cache.put(companyId, new Cached(disabled, System.currentTimeMillis()));
        return disabled;
    }

    public boolean isEnabled(Long companyId, String moduleKey) {
        return !disabledModules(companyId).contains(moduleKey);
    }

    /** Modül → açık mı haritası (tüm bilinen modüller). */
    public Map<String, Boolean> modules(Long companyId) {
        Set<String> disabled = disabledModules(companyId);
        Map<String, Boolean> out = new java.util.LinkedHashMap<>();
        ALL_MODULES.forEach(m -> out.put(m, !disabled.contains(m)));
        return out;
    }

    public void setModules(Long companyId, Map<String, Boolean> enabledByModule, Long actorId) {
        Map<String, Boolean> before = modules(companyId);
        for (Map.Entry<String, Boolean> e : enabledByModule.entrySet()) {
            if (!ALL_MODULES.contains(e.getKey())) {
                throw new BusinessRuleViolationException("Kapatılamayan veya bilinmeyen modül: " + e.getKey());
            }
            boolean on = Boolean.TRUE.equals(e.getValue());
            jdbc.update("INSERT INTO company_module_entitlements (company_id, module_key, enabled) VALUES (?, ?, ?) "
                    + "ON CONFLICT (company_id, module_key) DO UPDATE SET enabled = EXCLUDED.enabled",
                    companyId, e.getKey(), on);
            if (before.get(e.getKey()) != on) {
                log(companyId, "MODULE", e.getKey(), before.get(e.getKey()), on, actorId);
            }
        }
        cache.remove(companyId);
    }

    /** Ekran istisnaları: sayfa anahtarı (ör. SALES.INVOICES) → açık mı. Satır yoksa ekran açıktır (modül açıksa). */
    public Set<String> disabledScreens(Long companyId) {
        if (companyId == null) {
            return Set.of();
        }
        Cached c = screenCache.get(companyId);
        if (c != null && System.currentTimeMillis() - c.at() < TTL_MS) {
            return c.disabled();
        }
        Set<String> disabled = jdbc.queryForList(
                        "SELECT page_key FROM company_screen_entitlements WHERE company_id = ? AND enabled = FALSE",
                        String.class, companyId)
                .stream().collect(Collectors.toUnmodifiableSet());
        screenCache.put(companyId, new Cached(disabled, System.currentTimeMillis()));
        return disabled;
    }

    /** İzin anahtarı (sayfa veya buton) şirket için kapatılmış bir ekrana mı ait? (SALES.INVOICES.CREATE → SALES.INVOICES) */
    public boolean isScreenDisabled(Long companyId, String permissionKey) {
        Set<String> disabled = disabledScreens(companyId);
        if (disabled.isEmpty()) {
            return false;
        }
        String[] parts = permissionKey.split("\\.");
        return parts.length >= 2 && disabled.contains(parts[0] + "." + parts[1]);
    }

    /** Şirket yönetiminde açılıp kapatılabilen ekranlar (Sistem ve Kullanıcı Yönetimi hariç: kilitlenme riski). */
    public List<ScreenInfo> screens(Long companyId) {
        Set<String> disabled = disabledScreens(companyId);
        return com.serp.security.rbac.PermissionCatalog.PAGES.stream()
                .filter(p -> !p.module().equals("SYSTEM") && !p.module().equals("USERS"))
                .map(p -> new ScreenInfo(p.key(), p.module(), p.label(), !disabled.contains(p.key())))
                .toList();
    }

    public void setScreens(Long companyId, Map<String, Boolean> enabledByPage, Long actorId) {
        Set<String> valid = com.serp.security.rbac.PermissionCatalog.PAGES.stream()
                .filter(p -> !p.module().equals("SYSTEM") && !p.module().equals("USERS"))
                .map(com.serp.security.rbac.PermissionCatalog.Page::key).collect(Collectors.toSet());
        Set<String> disabledBefore = disabledScreens(companyId);
        for (Map.Entry<String, Boolean> e : enabledByPage.entrySet()) {
            if (!valid.contains(e.getKey())) {
                throw new BusinessRuleViolationException("Kapatılamayan veya bilinmeyen ekran: " + e.getKey());
            }
            boolean on = Boolean.TRUE.equals(e.getValue());
            if (on == !disabledBefore.contains(e.getKey())) {
                continue;
            }
            if (on) {
                jdbc.update("DELETE FROM company_screen_entitlements WHERE company_id = ? AND page_key = ?", companyId, e.getKey());
            } else {
                jdbc.update("INSERT INTO company_screen_entitlements (company_id, page_key, enabled) VALUES (?, ?, FALSE) "
                        + "ON CONFLICT (company_id, page_key) DO UPDATE SET enabled = FALSE", companyId, e.getKey());
            }
            log(companyId, "SCREEN", e.getKey(), !on, on, actorId);
        }
        screenCache.remove(companyId);
    }

    public List<PlanInfo> plans() {
        return jdbc.query("SELECT code, name, description, modules FROM plans ORDER BY sort_order",
                (rs, i) -> new PlanInfo(rs.getString(1), rs.getString(2), rs.getString(3), List.of(rs.getString(4).split(","))));
    }

    /** Paketi uygular: paketteki modüller açılır, diğerleri kapanır; ekran istisnaları korunur. */
    public void applyPlan(Long companyId, String planCode, Long actorId) {
        PlanInfo plan = plans().stream().filter(p -> p.code().equals(planCode)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Bilinmeyen paket: " + planCode));
        String old = jdbc.query("SELECT plan_code FROM companies WHERE id = ?", rs -> rs.next() ? rs.getString(1) : null, companyId);
        Map<String, Boolean> target = new java.util.LinkedHashMap<>();
        ALL_MODULES.forEach(m -> target.put(m, plan.modules().contains(m)));
        setModules(companyId, target, actorId);
        jdbc.update("UPDATE companies SET plan_code = ? WHERE id = ?", planCode, companyId);
        log(companyId, "PLAN", "plan_code", old, planCode, actorId);
    }

    public List<ChangeLogEntry> changeLog(Long companyId, int limit) {
        return jdbc.query("SELECT kind, target, old_value, new_value, changed_by, changed_at FROM entitlement_change_log "
                        + "WHERE company_id = ? ORDER BY changed_at DESC, id DESC LIMIT ?",
                (rs, i) -> new ChangeLogEntry(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        (Long) rs.getObject(5), rs.getTimestamp(6).toLocalDateTime()),
                companyId, limit);
    }

    private void log(Long companyId, String kind, String target, Object oldValue, Object newValue, Long actorId) {
        jdbc.update("INSERT INTO entitlement_change_log (company_id, kind, target, old_value, new_value, changed_by) VALUES (?, ?, ?, ?, ?, ?)",
                companyId, kind, target, oldValue == null ? null : String.valueOf(oldValue), String.valueOf(newValue), actorId);
    }
}
