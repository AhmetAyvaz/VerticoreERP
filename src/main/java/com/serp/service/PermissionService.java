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
