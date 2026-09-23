package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.security.CurrentUser;
import com.serp.service.PartyGroupService;
import com.serp.web.dto.PartyGroupDto;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. GÖREV bölüm 2 (Tedarikçi Grup Listesi, SATIN ALMA &gt; Kurulum) - bkz. CustomerGroupController (aynı desen/servis, PartyType.SUPPLIER ile). */
@RestController
@RequestMapping("/api/supplier-groups")
public class SupplierGroupController {

    private final PartyGroupService partyGroupService;

    public SupplierGroupController(PartyGroupService partyGroupService) {
        this.partyGroupService = partyGroupService;
    }

    @GetMapping
    public List<PartyGroupDto> list() {
        var user = CurrentUser.get();
        return partyGroupService.list(user.companyId(), PartyType.SUPPLIER);
    }

    @PostMapping
    public ResponseEntity<PartyGroupDto> create(@RequestBody PartyGroupDto request) {
        var user = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(partyGroupService.create(user.companyId(), PartyType.SUPPLIER, request));
    }

    @PutMapping("/{id}")
    public PartyGroupDto update(@PathVariable Long id, @RequestBody PartyGroupDto request) {
        var user = CurrentUser.get();
        return partyGroupService.update(user.companyId(), PartyType.SUPPLIER, id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        var user = CurrentUser.get();
        partyGroupService.delete(user.companyId(), PartyType.SUPPLIER, id);
        return ResponseEntity.noContent().build();
    }
}
