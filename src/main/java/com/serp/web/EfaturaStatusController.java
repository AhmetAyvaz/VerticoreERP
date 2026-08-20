package com.serp.web;

import com.serp.service.EfaturaMukellefiyetLookupService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. FieldConfigController (/api/config/fields) ile ayni desen - salt-okunur,
 * dar kapsamli config/lookup uc noktasi. Musteri/Tedarikci formundaki VKN/TCKN
 * alani 10/11 haneye ulastiginda tetiklenen asenkron "e-Fatura Mukellefi mi?"
 * sorgusu icindir (bkz. EfaturaMukellefiyetLookupService - Faz 1 yer tutucu).
 * Bu uc nokta yalnizca formda CANLI ONIZLEME (badge) icindir; gercek Musteri/
 * Tedarikci kaydina yazilan deger CustomerController/SupplierController'da
 * create/update sirasinda sunucu tarafinda AYRICA hesaplanir (istemciden gelen
 * deger asla guvenilmez/kaydedilmez).
 */
@RestController
public class EfaturaStatusController {

    private final EfaturaMukellefiyetLookupService lookupService;

    public EfaturaStatusController(EfaturaMukellefiyetLookupService lookupService) {
        this.lookupService = lookupService;
    }

    @GetMapping("/api/config/efatura-status")
    public Map<String, Boolean> lookup(@RequestParam("taxNumber") String taxNumber) {
        return Map.of("isEfaturaUser", lookupService.isEfaturaMukellefi(taxNumber));
    }
}
