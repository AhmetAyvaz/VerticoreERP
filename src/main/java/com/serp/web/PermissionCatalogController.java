package com.serp.web;

import com.serp.security.rbac.PermissionCatalog;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Frontend rota koruması için ekran → izin haritası (madde 242 adım 4). Kaynak {@link PermissionCatalog}; menü ve
 * API yetkilendirmesi de aynı tanımı kullanır. Eskiden burada frontend'in kendi kataloğunu admin girişinde
 * yüklediği {@code POST /api/permissions/sync} vardı - katalog artık backend'de tek kaynak, bu uç kaldırıldı.
 */
@RestController
public class PermissionCatalogController {

    /** {@code actions}: ekranın buton izin anahtarları (ör. SALES.INVOICES.UPDATE) - frontend bunlara sahip olmayan
     * kullanıcıdan ilgili butonları gizler. */
    public record RoutePermission(String route, String permissionKey, String label, List<String> actions) {}

    /** Uzundan kısaya sıralı - frontend en uzun eşleşen öneki kullanır. */
    @GetMapping("/api/config/route-permissions")
    public List<RoutePermission> routePermissions() {
        List<RoutePermission> out = new ArrayList<>();
        for (PermissionCatalog.Page p : PermissionCatalog.PAGES) {
            for (String route : p.routes()) {
                out.add(new RoutePermission(route, p.key(), p.label(),
                        p.actions().stream().map(p::actionKey).toList()));
            }
        }
        out.sort((a, b) -> Integer.compare(b.route().length(), a.route().length()));
        return out;
    }
}
