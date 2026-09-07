package com.serp.web;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.PermissionLevel;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.PermissionService;
import com.serp.service.UserPermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * role_module_permissions'i fiilen uygulayan guard (bkz. serp-spec.md SS11
 * ve SS15 ek gorev 11). Rol/sirket bilgisi artik JWT ile dogrulanmis
 * SecurityContext'ten okunur (bkz. SS15 ek gorev 12); /api/auth/** gibi
 * kimliksiz istekler zaten SecurityConfig tarafindan buraya ulasmadan
 * reddedilir, dolayisiyla burada authentication her zaman mevcuttur.
 */
public class RbacGuardInterceptor implements HandlerInterceptor {

    private final PermissionService permissionService;
    private final UserPermissionService userPermissionService;

    public RbacGuardInterceptor(PermissionService permissionService, UserPermissionService userPermissionService) {
        this.permissionService = permissionService;
        this.userPermissionService = userPermissionService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            return true;
        }

        String uri = request.getRequestURI();
        PermissionLevel level = resolveLevel(request.getMethod(), uri);

        // bkz. PROGRESS madde 130 (test.md TC-SEC-017/018) - /api/delivery-notes ve /api/returns
        // yönü (SALES/PURCHASE) gövdede taşır, URI'den tek modüle map edilemez. Eskiden guard HİÇ
        // uygulanmıyordu (yalnız kimlik doğrulama). Artık SALES VEYA PURCHASE erişimi (ilgili
        // seviyede) olan kullanıcı geçer; ikisi de yoksa 403.
        if (uri.startsWith("/api/delivery-notes") || uri.startsWith("/api/returns")) {
            boolean ok = permissionService.hasPermission(principal.companyId(), principal.role(), ErpModule.SALES, level)
                    || permissionService.hasPermission(principal.companyId(), principal.role(), ErpModule.PURCHASE, level)
                    || userPermissionService.grantsModuleAccess(principal.userId(), "SALES", level)
                    || userPermissionService.grantsModuleAccess(principal.userId(), "PURCHASE", level);
            if (ok) {
                return true;
            }
            return reject(
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "Bu islem icin yetkiniz yok: role=" + principal.role()
                            + ", module=SALES|PURCHASE, level=" + level);
        }

        ErpModule module = resolveModule(uri);
        if (module == null) {
            return true;
        }

        // (1) ESKI role_module_permissions denetimi (ADMIN her zaman geçer).
        if (permissionService.hasPermission(principal.companyId(), principal.role(), module, level)) {
            return true;
        }
        // (2) bkz. PROGRESS madde 115 QA (FINDING-9) - YENİ dinamik izin ağacı da onurlandırılır
        // (union): Rol Yönetimi'nden granular atama yapılmış bir kullanıcı da geçebilmeli.
        // /api/users|roles|audit-logs|permissions eski haritada SYSTEM'e düşer ama yeni katalogda
        // USERS modülündedir - her iki anahtar da denenir.
        for (String catalogModule : catalogModules(request.getRequestURI(), module)) {
            if (userPermissionService.grantsModuleAccess(principal.userId(), catalogModule, level)) {
                return true;
            }
        }
        return reject(
                response,
                HttpServletResponse.SC_FORBIDDEN,
                "Bu islem icin yetkiniz yok: role=" + principal.role() + ", module=" + module + ", level=" + level);
    }

    /** Eski {@link ErpModule} → yeni izin kataloğu modül anahtar(lar)ı. */
    private java.util.List<String> catalogModules(String uri, ErpModule legacyModule) {
        if (legacyModule == ErpModule.SYSTEM
                && (uri.startsWith("/api/users") || uri.startsWith("/api/roles")
                        || uri.startsWith("/api/permissions") || uri.startsWith("/api/audit-logs"))) {
            return java.util.List.of("USERS", "SYSTEM");
        }
        return java.util.List.of(legacyModule.name());
    }

    private boolean reject(HttpServletResponse response, int status, String message) throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + message.replace("\"", "'") + "\"}");
        return false;
    }

    private ErpModule resolveModule(String uri) {
        // bkz. PROGRESS madde 126 - Pricing & Contract Engine uç noktaları PRICING modülüne map.
        if (uri.startsWith("/api/v1/pricing/")) {
            return ErpModule.PRICING;
        }
        // bkz. PROGRESS madde 127 - e-Defter Management Engine.
        if (uri.startsWith("/api/v1/edefter/")) {
            return ErpModule.EDEFTER;
        }
        if (uri.startsWith("/api/sales/") || uri.startsWith("/api/sales-representatives")
                // bkz. PROGRESS madde 136 - POS uçları (registers/shifts/okc/day-end) SALES modülü.
                || uri.startsWith("/api/pos/")) {
            return ErpModule.SALES;
        }
        if (uri.startsWith("/api/purchases/")) {
            return ErpModule.PURCHASE;
        }
        if (uri.startsWith("/api/inventory/")) {
            return ErpModule.INVENTORY;
        }
        // bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi), INVENTORY'ye KARDEŞ modül.
        if (uri.startsWith("/api/wms/")) {
            return ErpModule.WMS;
        }
        if (uri.startsWith("/api/finance/")) {
            return ErpModule.FINANCE;
        }
        if (uri.startsWith("/api/accounting/")) {
            return ErpModule.ACCOUNTING;
        }
        // bkz. PROGRESS madde 115 QA bulgusu (FINDING-15) - /api/hr/** (personel/bordro/izin)
        // eskiden guard kapsamı dışındaydı.
        if (uri.startsWith("/api/hr/")) {
            return ErpModule.HR;
        }
        // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
        // REFACTORING" bölüm 9 - yeni Kullanıcı Yönetimi uç noktaları da SYSTEM modülüne dahil.
        if (uri.startsWith("/api/settings/")
                || uri.startsWith("/api/users")
                || uri.startsWith("/api/roles")
                || uri.startsWith("/api/permissions")
                || uri.startsWith("/api/audit-logs")
                || uri.startsWith("/api/system/")) {
            return ErpModule.SYSTEM;
        }
        // /api/delivery-notes, /api/returns: yon (SALES/PURCHASE) govde icinde oldugundan
        // URI'den tek moduie cozumlenemiyor -> preHandle icinde OZEL olarak (SALES VEYA
        // PURCHASE) kontrol edilir (bkz. madde 130). Buraya ulasilmaz.
        return null;
    }

    private PermissionLevel resolveLevel(String method, String uri) {
        // bkz. PHASE 1 (Muhasebe Altyapısı) - CONFLICT #3 çözümü: Yevmiye Fişi postalama
        // (/post) ve Mali Yıl kapatma/kilitleme/yeniden açma (/close, /lock, /reopen) da
        // "/approve" ile AYNI kritiklikte, mevcut üç-seviyeli (VIEW/EDIT/APPROVE) modele yeni
        // bir permission tablosu YAZMADAN eklendi.
        if (uri.endsWith("/approve")
                || uri.endsWith("/post")
                || uri.endsWith("/close")
                || uri.endsWith("/lock")
                || uri.endsWith("/reopen")) {
            return PermissionLevel.APPROVE;
        }
        // bkz. test.md §15 (RC-4) FAZ 2 - workflow geçiş kuralı yazımı, onay adımlarını/guard'ları
        // etkilediğinden güvenlik-kritiktir (SEC-02 ile aynı gerekçe): APPROVE seviyesi.
        if (!"GET".equalsIgnoreCase(method) && uri.startsWith("/api/settings/workflows")) {
            return PermissionLevel.APPROVE;
        }
        // bkz. "Integration Hub" - entegrasyon kimlik bilgileri (API key, secret) yazımı SEC-02
        // gerekçesiyle APPROVE ister. Health-check (POST .../health-check) da yazım sayılır.
        if (!"GET".equalsIgnoreCase(method) && uri.startsWith("/api/settings/integrations")) {
            return PermissionLevel.APPROVE;
        }
        // bkz. PROGRESS madde 127 - e-Defter'in kritik/geri-alınamaz aksiyonları (spec §58, §63
        // görev ayrılığı). Numaralandırma dönemi KİLİTLER; imza/gönderim geri alınamaz.
        if (uri.contains("/edefter/")
                && ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method))
                && (uri.endsWith("/lock-and-number") || uri.endsWith("/sign") || uri.endsWith("/submit"))) {
            return PermissionLevel.APPROVE;
        }
        // bkz. PROGRESS madde 126 - fiyat HESAPLAMA salt-okunur bir sorgudur (POST olsa da);
        // belge girişi yapan her SALES/PURCHASE kullanıcısı çağırır -> VIEW seviyesi yeterli.
        if (uri.endsWith("/pricing/calculate") || uri.endsWith("/pricing/calculate-batch")) {
            return PermissionLevel.VIEW;
        }
        // bkz. test.md SEC-02 - SYSTEM modülü tek blok: SYSTEM.EDIT olan kullanıcı parola
        // politikası (SEC_*), SMTP/entegratör sırları ve vergi/hesap eşleşmelerini de
        // değiştirebiliyordu. Güvenlik-kritik parametre yazımı için APPROVE seviyesi istenir
        // (SYSTEM içinde daha yüksek granülarite - tam alt-modül bölmesi §14 kapsamında).
        if (!"GET".equalsIgnoreCase(method) && uri.startsWith("/api/settings/parameters/")) {
            String key = uri.substring(uri.lastIndexOf('/') + 1).toUpperCase(java.util.Locale.ROOT);
            if (key.startsWith("SEC_")
                    || key.contains("PASSWORD")
                    || key.endsWith("_SECRET")
                    || key.endsWith("_API_KEY")
                    || key.endsWith("_TOKEN")
                    // bkz. test.md SEC-02 - muhasebe hesap eşleşmeleri (yevmiye yönlendirmesini
                    // etkiler) + vergi dilimleri (bordro/beyanname) de APPROVE ister.
                    || key.endsWith("_ACCOUNT")
                    || key.contains("TAX_BRACKET")
                    || key.contains("VAT_SUBACCOUNT")) {
                return PermissionLevel.APPROVE;
            }
        }
        if ("GET".equalsIgnoreCase(method)) {
            return PermissionLevel.VIEW;
        }
        return PermissionLevel.EDIT;
    }
}
