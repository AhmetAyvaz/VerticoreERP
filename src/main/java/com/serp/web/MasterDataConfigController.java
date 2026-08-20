package com.serp.web;

import com.serp.repository.MasterDataItemRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.MasterDataItemDto;
import com.serp.web.dto.MasterDataItemMapper;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. FieldConfigController (/api/config/fields) ile ayni desen - salt-okunur,
 * yalnizca AKTIF satirlari doner (Pasif satirlar burada gorunmez ama
 * MasterDataController'daki Kurulum tam listesinde/gecmis kayitlarda
 * gorunmeye devam eder - bkz. PROGRESS.md madde 38 Veri Guvenligi Kurali).
 * Gercek Musteri/Tedarikci/Fatura formlarinin dropdown kaynagi budur.
 */
@RestController
public class MasterDataConfigController {

    private final MasterDataItemRepository repository;

    public MasterDataConfigController(MasterDataItemRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/api/config/master-data")
    public List<MasterDataItemDto> getActiveItems(@RequestParam String category) {
        Long companyId = CurrentUser.get().companyId();
        return repository
                .findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(companyId, category)
                .stream()
                .map(MasterDataItemMapper::toDto)
                .toList();
    }
}
