package com.serp.web;

import com.serp.domain.user.PermissionNode;
import com.serp.domain.user.UserRole;
import com.serp.repository.PermissionNodeRepository;
import com.serp.security.CurrentUser;
import com.serp.service.ForbiddenOperationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 115 (Full RBAC) - "Dinamik ve Tam Kapsamlı İstemci Yetkilendirme".
 *
 * <p>Frontend'in {@code auth/permissionCatalog.ts} declarative izin ağacı TEK KAYNAKTIR;
 * bu uç nokta o katalogu {@code permissions} tablosuna **upsert** eder (eksik düğümleri
 * ekler, mevcut düğümlerin label/module/sort_order/parent alanlarını günceller - **hiçbir
 * satır SİLİNMEZ**, mevcut {@code role_permissions}/{@code user_permission_overrides} korunur).
 * Admin uygulamayı açtığında bir kez idempotent olarak çağrılır → ileride kataloğa eklenen
 * yeni bir buton anahtarı, kod dışı hiçbir işlem gerektirmeden Rol/İzin ekranındaki ağaca
 * ve {@code UserPermissionService.effectivePermissionKeys} (ADMIN'e otomatik) çözümüne düşer.
 */
@RestController
@RequestMapping("/api/permissions")
public class PermissionCatalogController {

    private final PermissionNodeRepository permissionNodeRepository;

    public PermissionCatalogController(PermissionNodeRepository permissionNodeRepository) {
        this.permissionNodeRepository = permissionNodeRepository;
    }

    public record CatalogNode(String key, String label, String module, String level, String parentKey, Integer sortOrder) {}

    @PostMapping("/sync")
    @Transactional
    public Map<String, Object> sync(@RequestBody List<CatalogNode> catalog) {
        if (CurrentUser.get().role() != UserRole.ADMIN) {
            throw new ForbiddenOperationException("İzin kataloğu senkronizasyonu yalnızca ADMIN tarafından yapılabilir.");
        }
        if (catalog == null || catalog.isEmpty()) {
            return Map.of("inserted", 0, "updated", 0);
        }

        Map<String, PermissionNode> byKey = new HashMap<>();
        for (PermissionNode node : permissionNodeRepository.findAll()) {
            byKey.put(node.getKey(), node);
        }

        int inserted = 0;
        int updated = 0;

        // 1. geçiş: düğümleri parent'sız ekle/güncelle (parent id'leri 2. geçişte çöz).
        for (CatalogNode c : catalog) {
            if (c.key() == null || c.key().isBlank()) {
                continue;
            }
            PermissionNode node = byKey.get(c.key());
            if (node == null) {
                node = new PermissionNode();
                node.setKey(c.key());
                node.setLevel(safeLevel(c.level()));
                node.setLabel(c.label() == null ? c.key() : c.label());
                node.setModule(c.module());
                node.setSortOrder(c.sortOrder() == null ? 0 : c.sortOrder());
                node = permissionNodeRepository.save(node);
                byKey.put(c.key(), node);
                inserted++;
            } else {
                boolean dirty = false;
                if (c.label() != null && !c.label().equals(node.getLabel())) {
                    node.setLabel(c.label());
                    dirty = true;
                }
                if (!java.util.Objects.equals(c.module(), node.getModule())) {
                    node.setModule(c.module());
                    dirty = true;
                }
                String level = safeLevel(c.level());
                if (!level.equals(node.getLevel())) {
                    node.setLevel(level);
                    dirty = true;
                }
                if (c.sortOrder() != null && !c.sortOrder().equals(node.getSortOrder())) {
                    node.setSortOrder(c.sortOrder());
                    dirty = true;
                }
                if (dirty) {
                    updated++;
                }
            }
        }

        // 2. geçiş: parent bağları.
        for (CatalogNode c : catalog) {
            if (c.key() == null || c.parentKey() == null) {
                continue;
            }
            PermissionNode node = byKey.get(c.key());
            PermissionNode parent = byKey.get(c.parentKey());
            if (node != null && parent != null && !java.util.Objects.equals(node.getParentId(), parent.getId())) {
                node.setParentId(parent.getId());
            }
        }

        permissionNodeRepository.saveAll(byKey.values());
        return Map.of("inserted", inserted, "updated", updated, "total", byKey.size());
    }

    private static String safeLevel(String level) {
        if (level == null) {
            return "BUTTON";
        }
        return switch (level.toUpperCase(java.util.Locale.ROOT)) {
            case "MODULE", "PAGE", "TAB", "BUTTON" -> level.toUpperCase(java.util.Locale.ROOT);
            default -> "BUTTON";
        };
    }
}
