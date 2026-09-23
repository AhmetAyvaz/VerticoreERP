package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.security.CurrentUser;
import com.serp.service.PartyGroupService;
import com.serp.web.dto.PartyGroupDto;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. GÖREV bölüm 2 (Müşteri Grup Listesi, SATIŞ &gt; Kurulum). Kasıtlı
 * olarak `/api/sales/...` ÖN EKİNDE DEĞİL. Yetkilendirme (madde 242 adım 4) {@link RbacGuardInterceptor}
 * + izin kataloğundaki "Müşteri Grup Listesi" ekranı (SALES.CUSTOMER_GROUPS görüntüle/ekle/düzenle/sil)
 * ile yapılır - eskiden rol adına bağlı sabit bir ADMIN/MANAGER kontrolü vardı. Gerçek iş kuralları (2-seviye kısıtı, yetim-önleyici
 * silme) {@link PartyGroupService}'te - bkz. SupplierGroupController (aynı
 * servis, PartyType.SUPPLIER ile).
 */
@RestController
@RequestMapping("/api/customer-groups")
public class CustomerGroupController {

    private final PartyGroupService partyGroupService;

    public CustomerGroupController(PartyGroupService partyGroupService) {
        this.partyGroupService = partyGroupService;
    }

    @GetMapping
    public List<PartyGroupDto> list() {
        var user = CurrentUser.get();
        return partyGroupService.list(user.companyId(), PartyType.CUSTOMER);
    }

    @PostMapping
    public ResponseEntity<PartyGroupDto> create(@RequestBody PartyGroupDto request) {
        var user = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(partyGroupService.create(user.companyId(), PartyType.CUSTOMER, request));
    }

    @PutMapping("/{id}")
    public PartyGroupDto update(@PathVariable Long id, @RequestBody PartyGroupDto request) {
        var user = CurrentUser.get();
        return partyGroupService.update(user.companyId(), PartyType.CUSTOMER, id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        var user = CurrentUser.get();
        partyGroupService.delete(user.companyId(), PartyType.CUSTOMER, id);
        return ResponseEntity.noContent().build();
    }
}
