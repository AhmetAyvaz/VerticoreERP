package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.DataQualityAuditService;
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

    public DataQualityAuditController(DataQualityAuditService dataQualityAuditService) {
        this.dataQualityAuditService = dataQualityAuditService;
    }

    @GetMapping("/tax-identities")
    public List<TaxIdentityAuditRowDto> auditTaxIdentities() {
        var user = CurrentUser.get();
        return dataQualityAuditService.auditTaxIdentities(user.companyId());
    }
}
