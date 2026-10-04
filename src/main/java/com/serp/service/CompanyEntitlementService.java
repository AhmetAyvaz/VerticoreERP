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
 * Paketlerin kendisi de burada tanımlanır (Paket Oluşturucu): yalnızca modül seti (ticari/fiyatlandırma bilgisi) -
 * bkz. kullanıcı direktifi "Paket sadece modül/fiyatlandırma için kalsın": parametre/İş Akışı/Numaratör gibi
 * işletme ayrıntıları PAKETTEN GELMEZ, her şirket için platform ekibi tarafından sihirbazda/Yönet ekranında
 * elle ayarlanır (şirket kendi "Sistem" modülüne hiç erişemez).
 */
@Service
public class CompanyEntitlementService {

    public static final List<String> ALL_MODULES = List.of(
            "SALES", "PURCHASE", "INVENTORY", "WMS", "PRICING", "FINANCE", "ACCOUNTING", "EDEFTER", "HR", "STOREFRONT");
    /** bkz. Faz S - ayrıca satılan modüller: şirkete AÇIKÇA açılmadıkça (enabled=true satırı) kapalı sayılır; satır yokluğu = kapalı. */
    static final Set<String> OPT_IN_MODULES = Set.of("STOREFRONT");
    private static final long TTL_MS = 30_000;

    private record Cached(Set<String> disabled, long at) {}

    public record ScreenInfo(String key, String module, String label, boolean enabled) {}

    public record PlanInfo(String code, String name, String description, List<String> modules) {}

    public record ChangeLogEntry(String kind, String target, String oldValue, String newValue, Long changedBy, java.time.LocalDateTime changedAt) {}

    private final JdbcTemplate jdbc;
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();
    private final Map<Long, Cached> screenCache = new ConcurrentHashMap<>();

    private final StorefrontRoleService storefrontRoleService;

    public CompanyEntitlementService(JdbcTemplate jdbc, StorefrontRoleService storefrontRoleService) {
        this.jdbc = jdbc;
        this.storefrontRoleService = storefrontRoleService;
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
        Set<String> disabled = new java.util.HashSet<>(jdbc.queryForList(
                "SELECT module_key FROM company_module_entitlements WHERE company_id = ? AND enabled = FALSE",
                String.class, companyId));
        Set<String> explicitlyOn = new java.util.HashSet<>(jdbc.queryForList(
                "SELECT module_key FROM company_module_entitlements WHERE company_id = ? AND enabled = TRUE",
                String.class, companyId));
        OPT_IN_MODULES.stream().filter(m -> !explicitlyOn.contains(m)).forEach(disabled::add);
        disabled = Set.copyOf(disabled);
        cache.put(companyId, new Cached(disabled, System.currentTimeMillis()));
        return disabled;
    }

    /** bkz. Faz S / S2e - şirkete satılan vitrin tipleri (B2B, B2C); platform ekibi belirler. */
    public List<String> allowedStorefrontTypes(Long companyId) {
        return jdbc.queryForList("SELECT storefront_type FROM company_storefront_types WHERE company_id = ? ORDER BY 1", String.class, companyId);
    }

    public void setAllowedStorefrontTypes(Long companyId, boolean b2b, boolean b2c) {
        jdbc.update("DELETE FROM company_storefront_types WHERE company_id = ?", companyId);
        if (b2b) {
            jdbc.update("INSERT INTO company_storefront_types (company_id, storefront_type) VALUES (?, 'B2B')", companyId);
        }
        if (b2c) {
            jdbc.update("INSERT INTO company_storefront_types (company_id, storefront_type) VALUES (?, 'B2C')", companyId);
        }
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

    /** Modülün gerçek veri varlığını gösteren "imza" tablosu (best-effort; SYSTEM/USERS kapatılamaz, imzası yok). */
    private static final Map<String, String> MODULE_SIGNATURE_TABLE = Map.of(
            "SALES", "invoices", "PURCHASE", "purchase_invoices", "INVENTORY", "products", "WMS", "warehouses",
            "PRICING", "price_lists", "FINANCE", "cash_bank_accounts", "ACCOUNTING", "journal_entries",
            "EDEFTER", "edefter_periods", "HR", "employees", "STOREFRONT", "storefronts");

    /** Modülde şirketin zaten var olan veri sayısı (0 = veri yok, güvenle kapatılabilir). */
    public long dataCountInModule(Long companyId, String moduleKey) {
        String table = MODULE_SIGNATURE_TABLE.get(moduleKey);
        if (table == null) {
            return 0;
        }
        try {
            Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE company_id = ?", Long.class, companyId);
            return n == null ? 0 : n;
        } catch (org.springframework.dao.DataAccessException e) {
            return 0; // tablo yoksa/erişilemezse veri kontrolü atlanır, kapatma engellenmez
        }
    }

    public void setModules(Long companyId, Map<String, Boolean> enabledByModule, Long actorId) {
        setModules(companyId, enabledByModule, actorId, false);
    }

    /**
     * @param force true ise, üzerinde zaten veri olan bir modül uyarı olmadan kapatılır (bkz. denetim bulgusu:
     *              platform çalışanı bir modülü kapattığında şirketin o modüldeki - ör. muhasebe fişleri gibi
     *              VUK kapsamında saklanması zorunlu - mevcut verisi anında erişilemez oluyordu, hiç uyarı yoktu).
     */
    public void setModules(Long companyId, Map<String, Boolean> enabledByModule, Long actorId, boolean force) {
        Map<String, Boolean> before = modules(companyId);
        if (!force) {
            for (Map.Entry<String, Boolean> e : enabledByModule.entrySet()) {
                boolean turningOff = Boolean.TRUE.equals(before.get(e.getKey())) && !Boolean.TRUE.equals(e.getValue());
                if (turningOff) {
                    long n = dataCountInModule(companyId, e.getKey());
                    if (n > 0) {
                        throw new BusinessRuleViolationException(
                                "Bu modülde şirketin " + n + " kayıtlı verisi var; kapatılırsa bu verilere erişilemez. "
                                        + "Yine de kapatmak istiyorsanız onaylayın.");
                    }
                }
            }
        }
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
            if (on && "STOREFRONT".equals(e.getKey())) {
                storefrontRoleService.ensureRoles(companyId); // bkz. Faz S / S2a - vitrin rol şablonları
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
        applyPlan(companyId, planCode, actorId, false);
    }

    public void applyPlan(Long companyId, String planCode, Long actorId, boolean force) {
        PlanInfo plan = plans().stream().filter(p -> p.code().equals(planCode)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Bilinmeyen paket: " + planCode));
        String old = jdbc.query("SELECT plan_code FROM companies WHERE id = ?", rs -> rs.next() ? rs.getString(1) : null, companyId);
        Map<String, Boolean> target = new java.util.LinkedHashMap<>();
        ALL_MODULES.forEach(m -> target.put(m, plan.modules().contains(m)));
        setModules(companyId, target, actorId, force);
        jdbc.update("UPDATE companies SET plan_code = ? WHERE id = ?", planCode, companyId);
        log(companyId, "PLAN", "plan_code", old, planCode, actorId);
    }

    /** bkz. ISLETME_KURULUM_BULGULARI.md madde 7 - "Paket" alanında kullanıcı "Tüm modüller
     * açık (paket yok)" seçtiğinde (planCode boş) hiçbir şey yapılmıyordu; sektör ön ayarının
     * (Şablon) kendi paketi (varsa) sessizce yürürlükte kalıyordu. Kullanıcının açık "paket yok"
     * seçimini gerçekten uygular: tüm modülleri açar, plan_code'u temizler. */
    public void clearPlan(Long companyId, Long actorId) {
        String old = jdbc.query("SELECT plan_code FROM companies WHERE id = ?", rs -> rs.next() ? rs.getString(1) : null, companyId);
        Map<String, Boolean> target = new java.util.LinkedHashMap<>();
        Map<String, Boolean> current = modules(companyId);
        // ayrıca satılan modüller (STOREFRONT) "tüm modüller" seçimiyle kendiliğinden açılmaz; mevcut durumu korunur
        ALL_MODULES.forEach(m -> target.put(m, OPT_IN_MODULES.contains(m) ? current.get(m) : true));
        setModules(companyId, target, actorId, true);
        jdbc.update("UPDATE companies SET plan_code = NULL WHERE id = ?", companyId);
        log(companyId, "PLAN", "plan_code", old, null, actorId);
    }

    public record CreatePlanRequest(String code, String name, String description, List<String> modules) {}

    /** Yeni paket tanımlar (Paket Oluşturucu). Kod benzersiz olmalı; sıra en sona eklenir. */
    public PlanInfo createPlan(CreatePlanRequest req) {
        validatePlan(req.code(), req.name(), req.modules());
        if (jdbc.queryForObject("SELECT COUNT(*) FROM plans WHERE code = ?", Integer.class, req.code()) > 0) {
            throw new BusinessRuleViolationException("Bu kodla bir paket zaten var: " + req.code());
        }
        int nextOrder = jdbc.queryForObject("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM plans", Integer.class);
        jdbc.update("INSERT INTO plans (code, name, description, modules, sort_order) VALUES (?, ?, ?, ?, ?)",
                req.code(), req.name(), req.description(), String.join(",", req.modules()), nextOrder);
        return plans().stream().filter(p -> p.code().equals(req.code())).findFirst().orElseThrow();
    }

    /** Var olan paketi düzenler (kod sabit kalır). Kullanımdaki şirketler yeni değerleri yalnızca yeniden uygulandığında alır. */
    public PlanInfo updatePlan(String code, CreatePlanRequest req) {
        validatePlan(code, req.name(), req.modules());
        int n = jdbc.update("UPDATE plans SET name = ?, description = ?, modules = ? WHERE code = ?",
                req.name(), req.description(), String.join(",", req.modules()), code);
        if (n == 0) {
            throw new BusinessRuleViolationException("Bilinmeyen paket: " + code);
        }
        return plans().stream().filter(p -> p.code().equals(code)).findFirst().orElseThrow();
    }

    /** Kullanımdaki (bir şirkete atanmış) paket silinemez. */
    public void deletePlan(String code) {
        int inUse = jdbc.queryForObject("SELECT COUNT(*) FROM companies WHERE plan_code = ?", Integer.class, code);
        if (inUse > 0) {
            throw new BusinessRuleViolationException("Bu paket " + inUse + " şirkette kullanımda, silinemez.");
        }
        if (jdbc.update("DELETE FROM plans WHERE code = ?", code) == 0) {
            throw new BusinessRuleViolationException("Bilinmeyen paket: " + code);
        }
    }

    private void validatePlan(String code, String name, List<String> modules) {
        if (code == null || !code.matches("[A-Z][A-Z0-9_]{1,29}")) {
            throw new BusinessRuleViolationException("Paket kodu büyük harf/rakam/altçizgi ile 2-30 karakter olmalıdır.");
        }
        if (name == null || name.isBlank() || name.length() > 100) {
            throw new BusinessRuleViolationException("Paket adı 1-100 karakter olmalıdır.");
        }
        if (modules == null || modules.isEmpty() || !modules.stream().allMatch(ALL_MODULES::contains)) {
            throw new BusinessRuleViolationException("Modül seti geçersiz (bilinen modüllerden en az biri seçilmeli).");
        }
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
