package com.serp.service;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Platform ekibi rolleri (bkz. V287 - şirket rol şablonlarından AYRI). Bir rol, platform işlemlerinden hangilerini
 * yapabildiğini VE destek oturumu (şirket adına giriş) açıp açamayacağını taşır.
 */
@Service
public class PlatformRoleService {

    public record RoleInfo(String code, String name, List<String> permissions, boolean canSupport) {}

    private final JdbcTemplate jdbc;

    public PlatformRoleService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<RoleInfo> roles() {
        return jdbc.query("SELECT code, name, permissions, can_support FROM platform_roles ORDER BY sort_order",
                (rs, i) -> new RoleInfo(rs.getString(1), rs.getString(2), List.of(rs.getString(3).split(",")), rs.getBoolean(4)));
    }

    public RoleInfo role(String code) {
        return roles().stream().filter(r -> r.code().equals(code)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Bilinmeyen platform rolü: " + code));
    }

    /** Bu kullanıcı destek oturumu açabilir mi (rolü yoksa hayır). */
    public boolean canSupport(String platformRoleCode) {
        if (platformRoleCode == null) {
            return false;
        }
        return roles().stream().anyMatch(r -> r.code().equals(platformRoleCode) && r.canSupport());
    }

    public RoleInfo createRole(String code, String name, List<String> permissions, boolean canSupport) {
        validate(code, name, permissions);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM platform_roles WHERE code = ?", Integer.class, code) > 0) {
            throw new BusinessRuleViolationException("Bu kodla bir rol zaten var: " + code);
        }
        int nextOrder = jdbc.queryForObject("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM platform_roles", Integer.class);
        jdbc.update("INSERT INTO platform_roles (code, name, permissions, can_support, sort_order) VALUES (?, ?, ?, ?, ?)",
                code, name, String.join(",", permissions), canSupport, nextOrder);
        return role(code);
    }

    public RoleInfo updateRole(String code, String name, List<String> permissions, boolean canSupport) {
        validate(code, name, permissions);
        if (jdbc.update("UPDATE platform_roles SET name = ?, permissions = ?, can_support = ? WHERE code = ?",
                name, String.join(",", permissions), canSupport, code) == 0) {
            throw new BusinessRuleViolationException("Bilinmeyen platform rolü: " + code);
        }
        return role(code);
    }

    public void deleteRole(String code) {
        if ("SUPER_ADMIN".equals(code)) {
            throw new BusinessRuleViolationException("Süper Yönetici rolü silinemez.");
        }
        int inUse = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE platform_role_code = ?", Integer.class, code);
        if (inUse > 0) {
            throw new BusinessRuleViolationException("Bu rol " + inUse + " kullanıcıda atanmış, silinemez.");
        }
        if (jdbc.update("DELETE FROM platform_roles WHERE code = ?", code) == 0) {
            throw new BusinessRuleViolationException("Bilinmeyen platform rolü: " + code);
        }
    }

    private void validate(String code, String name, List<String> permissions) {
        if (code == null || !code.matches("[A-Z][A-Z0-9_]{1,29}")) {
            throw new BusinessRuleViolationException("Rol kodu büyük harf/rakam/altçizgi ile 2-30 karakter olmalıdır.");
        }
        if (name == null || name.isBlank() || name.length() > 100) {
            throw new BusinessRuleViolationException("Rol adı 1-100 karakter olmalıdır.");
        }
        if (permissions == null || permissions.isEmpty()) {
            throw new BusinessRuleViolationException("En az bir yetki seçilmelidir.");
        }
    }
}
