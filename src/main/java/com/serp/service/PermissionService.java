package com.serp.service;

import org.springframework.stereotype.Service;

/**
 * Platform geneli (şirketler üstü) yetki kontrolü. Şirket içi yetkilendirme artık TAMAMEN izin ağacından
 * ({@link UserPermissionService} + {@code RbacGuardInterceptor}, madde 242 adım 4) yapılır - eski
 * {@code role_module_permissions} matrisi ve rol-adına bağlı {@code requireAdminOrManager} kaldırıldı (V238).
 */
@Service
public class PermissionService {

    /** bkz. madde 159 (V165) — normal (company_id bazlı) roles/role_permissions matrisinin
     * DIŞINDA, "Şirketler" gibi platform-geneli ekranlar için. {@code isPlatformAdmin} JWT'de
     * DEĞİL (bkz. AuthenticatedPrincipal) - çağıran controller kullanıcıyı DB'den taze okuyup
     * geçirir. */
    public void requirePlatformAdmin(Boolean isPlatformAdmin) {
        if (!Boolean.TRUE.equals(isPlatformAdmin)) {
            throw new ForbiddenOperationException(
                    "Bu ekrana erisim yetkiniz yok: yalnızca platform yoneticileri erisebilir.");
        }
    }
}
