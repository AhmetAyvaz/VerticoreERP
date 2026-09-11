package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.DataQualityAuditService;
import com.serp.service.PermissionService;
import com.serp.web.dto.TaxIdentityAuditRowDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. GIB_GONDERIM_DENETIM_RAPORU.md BULGA-4 - müşteri/tedarikçi kartlarındaki geçersiz
 * VKN/TCKN'leri toplu görünür kılan, salt-okunur, tek amaçlı bir denetim ucu. Kasıtlı olarak
 * `/api/settings/...` önekinde DEĞİL - {@link NumeratorController} ile AYNI gerekçe: sabit
 * ADMIN/MANAGER tabanı, yapılandırılabilir RBAC matrisinden bağımsız.
 */
@RestController
@RequestMapping("/api/admin/data-audit")
public class DataQualityAuditController {

    private final DataQualityAuditService dataQualityAuditService;
    private final PermissionService permissionService;

    public DataQualityAuditController(DataQualityAuditService dataQualityAuditService, PermissionService permissionService) {
        this.dataQualityAuditService = dataQualityAuditService;
        this.permissionService = permissionService;
    }

    @GetMapping("/tax-identities")
    public List<TaxIdentityAuditRowDto> auditTaxIdentities() {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        return dataQualityAuditService.auditTaxIdentities(user.companyId());
    }
}
