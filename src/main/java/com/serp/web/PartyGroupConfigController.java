package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.security.CurrentUser;
import com.serp.service.PartyGroupService;
import com.serp.web.dto.PartyGroupDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. GÖREV bölüm 2 - {@link FieldConfigController}/{@link MasterDataConfigController} ile
 * AYNI desen: Kurulum ekranı (CustomerGroupController/SupplierGroupController) tam CRUD +
 * ADMIN/MANAGER guard'ı taşırken, gerçek Müşteri/Tedarikçi Tanımlama formlarının "Müşteri
 * Grubu"/"Tedarikçi Grubu" dropdown'unu besleyen bu uç nokta salt-okunur ve HERKESE (herhangi
 * bir kimliği doğrulanmış kullanıcıya) açıktır - bir satış personelinin yeni müşteri
 * oluştururken grup seçebilmesi için Admin/Manager olması gerekmez, yalnızca grup TANIMLARINI
 * yönetmek (Kurulum ekranı) için gerekir.
 */
@RestController
public class PartyGroupConfigController {

    private final PartyGroupService partyGroupService;

    public PartyGroupConfigController(PartyGroupService partyGroupService) {
        this.partyGroupService = partyGroupService;
    }

    @GetMapping("/api/config/party-groups")
    public List<PartyGroupDto> list(@RequestParam String partyType) {
        Long companyId = CurrentUser.get().companyId();
        return partyGroupService.list(companyId, PartyType.valueOf(partyType));
    }
}
