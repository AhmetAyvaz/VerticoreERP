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

    private final JdbcTemplate jdbc;
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();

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

    public void setModules(Long companyId, Map<String, Boolean> enabledByModule) {
        for (Map.Entry<String, Boolean> e : enabledByModule.entrySet()) {
            if (!ALL_MODULES.contains(e.getKey())) {
                throw new BusinessRuleViolationException("Kapatılamayan veya bilinmeyen modül: " + e.getKey());
            }
            jdbc.update("INSERT INTO company_module_entitlements (company_id, module_key, enabled) VALUES (?, ?, ?) "
                    + "ON CONFLICT (company_id, module_key) DO UPDATE SET enabled = EXCLUDED.enabled",
                    companyId, e.getKey(), Boolean.TRUE.equals(e.getValue()));
        }
        cache.remove(companyId);
    }
}
