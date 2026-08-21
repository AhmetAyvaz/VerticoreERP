package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.security.CurrentUser;
import com.serp.service.PartyGroupService;
import com.serp.service.PermissionService;
import com.serp.web.dto.PartyGroupDto;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. GÖREV bölüm 2 (Müşteri Grup Listesi, SATIŞ &gt; Kurulum). Kasıtlı
 * olarak `/api/sales/...` ÖN EKİNDE DEĞİL - {@link RbacGuardInterceptor}
 * yalnızca /api/sales/** öneki için modül bazlı (SALES) RBAC uygular;
 * bu ekran ise o yapılandırılabilir matristen bağımsız, sabit bir
 * ADMIN/MANAGER tabanı gerektirdiğinden ({@link PermissionService#requireAdminOrManager})
 * kasıtlı olarak o interceptor'ın kapsamı dışında tutulur (çifte/çelişen
 * bir yetki katmanı oluşturmamak için) - tüm gerçek yetkilendirme burada,
 * tek yerde yapılır. Gerçek iş kuralları (2-seviye kısıtı, yetim-önleyici
 * silme) {@link PartyGroupService}'te - bkz. SupplierGroupController (aynı
 * servis, PartyType.SUPPLIER ile).
 */
@RestController
@RequestMapping("/api/customer-groups")
public class CustomerGroupController {

    private final PartyGroupService partyGroupService;
    private final PermissionService permissionService;

    public CustomerGroupController(PartyGroupService partyGroupService, PermissionService permissionService) {
        this.partyGroupService = partyGroupService;
        this.permissionService = permissionService;
    }

    @GetMapping
    public List<PartyGroupDto> list() {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        return partyGroupService.list(user.companyId(), PartyType.CUSTOMER);
    }

    @PostMapping
    public ResponseEntity<PartyGroupDto> create(@RequestBody PartyGroupDto request) {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(partyGroupService.create(user.companyId(), PartyType.CUSTOMER, request));
    }

    @PutMapping("/{id}")
    public PartyGroupDto update(@PathVariable Long id, @RequestBody PartyGroupDto request) {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        return partyGroupService.update(user.companyId(), PartyType.CUSTOMER, id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        partyGroupService.delete(user.companyId(), PartyType.CUSTOMER, id);
        return ResponseEntity.noContent().build();
    }
}
