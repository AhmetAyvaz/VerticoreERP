package com.serp.service;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.PermissionLevel;
import com.serp.domain.user.RoleModulePermission;
import com.serp.domain.user.UserRole;
import com.serp.repository.RoleModulePermissionRepository;
import org.springframework.stereotype.Service;

/**
 * role_module_permissions'i fiilen degerlendiren yetkilendirme servisi
 * (bkz. serp-spec.md SS11, SS13 ve SS15 ek gorev 11). ADMIN rolu her zaman
 * yetkilidir; diger roller icin ilgili sirket+rol+modul satiri yoksa erisim
 * reddedilir (fail-closed).
 */
@Service
public class PermissionService {

    private final RoleModulePermissionRepository roleModulePermissionRepository;

    public PermissionService(RoleModulePermissionRepository roleModulePermissionRepository) {
        this.roleModulePermissionRepository = roleModulePermissionRepository;
    }

    /**
     * bkz. GÖREV bölüm 2.A - Müşteri/Tedarikçi Grup Yönetimi ekranları
     * "Kurulum" sekmesinde yer alsa da role_module_permissions matrisindeki
     * (VIEW/EDIT/APPROVE) yapılandırılabilir izinlerden BAĞIMSIZ, sabit bir
     * taban olarak varsayılan durumda yalnızca ADMIN ve MANAGER erişebilir.
     * Bu, bir yöneticinin başka bir role (örn. SATIS_PERSONELI) SALES
     * modülünde genel EDIT izni vermesi durumunda bile bu ekranların
     * korunmuş kalmasını sağlar.
     */
    public void requireAdminOrManager(UserRole role) {
        if (role != UserRole.ADMIN && role != UserRole.MANAGER) {
            throw new ForbiddenOperationException(
                    "Bu ekrana erisim yetkiniz yok: yalnizca Admin ve Manager rolleri erisebilir (rol=" + role + ")");
        }
    }

    /** bkz. madde 159 (V165) — normal (company_id bazlı) roles/role_permissions matrisinin
     * DIŞINDA, "Şirketler" gibi platform-geneli ekranlar için. {@code isPlatformAdmin} JWT'de
     * DEĞİL (bkz. AuthenticatedPrincipal) - çağıran controller kullanıcıyı DB'den taze okuyup
     * geçirir. */
    public void requirePlatformAdmin(Boolean isPlatformAdmin) {
        if (!Boolean.TRUE.equals(isPlatformAdmin)) {
            throw new ForbiddenOperationException(
                    "Bu ekrana erisim yetkiniz yok: yalnizca platform yoneticileri erisebilir.");
        }
    }

    public boolean hasPermission(Long companyId, UserRole role, ErpModule module, PermissionLevel level) {
        if (role == UserRole.ADMIN) {
            return true;
        }
        return roleModulePermissionRepository
                .findByCompanyIdAndRoleAndModule(companyId, role, module)
                .map(permission -> switch (level) {
                    case VIEW -> Boolean.TRUE.equals(permission.getCanView());
                    case EDIT -> Boolean.TRUE.equals(permission.getCanEdit());
                    case APPROVE -> Boolean.TRUE.equals(permission.getCanApprove());
                })
                .orElse(false);
    }
}
