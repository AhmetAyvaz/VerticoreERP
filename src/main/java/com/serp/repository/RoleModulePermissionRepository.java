package com.serp.repository;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.RoleModulePermission;
import com.serp.domain.user.UserRole;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleModulePermissionRepository extends JpaRepository<RoleModulePermission, Long> {

    Optional<RoleModulePermission> findByCompanyIdAndRoleAndModule(Long companyId, UserRole role, ErpModule module);

    /** bkz. CompanyProvisioningService (madde 159) - yeni şirket oluştururken şablon şirketin
     * eski/legacy RBAC matrisini (bkz. [[two-rbac-layers-trap]]) klonlamak için. */
    List<RoleModulePermission> findByCompanyId(Long companyId);
}
