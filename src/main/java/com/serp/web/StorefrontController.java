package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.StorefrontService;
import com.serp.web.dto.StorefrontDto;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S2b - vitrin kaydı/ayarları (STOREFRONT.STOREFRONTS). Yayına alma/askıya alma platform ekibindedir (S2e). */
@RestController
@RequestMapping("/api/storefront/storefronts")
public class StorefrontController {

    private final StorefrontService service;
    private final com.serp.service.search.StoreSearchIndexer indexer;

    public StorefrontController(StorefrontService service, com.serp.service.search.StoreSearchIndexer indexer) {
        this.service = service;
        this.indexer = indexer;
    }

    @GetMapping
    public List<StorefrontDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @GetMapping("/allowed-types")
    public List<String> allowedTypes() {
        return service.allowedTypes(CurrentUser.get().companyId());
    }

    @GetMapping("/{id}")
    public StorefrontDto get(@PathVariable Long id) {
        return service.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping
    public StorefrontDto create(@RequestBody StorefrontDto body) {
        return service.create(CurrentUser.get().companyId(), body);
    }

    @PutMapping("/{id}")
    public StorefrontDto update(@PathVariable Long id, @RequestBody StorefrontDto body) {
        return service.update(CurrentUser.get().companyId(), id, body);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
    }

    /** Harici arama motoru (Typesense) etkinse vitrin dizinini baştan kurar ve tüm yayındaki ürünleri yeniden gönderir. @return gönderilen belge sayısı */
    @org.springframework.web.bind.annotation.PostMapping("/{id}/reindex")
    public java.util.Map<String, Object> reindex(@PathVariable Long id) {
        service.get(CurrentUser.get().companyId(), id); // vitrin şirkete ait olmalı
        return java.util.Map.of("indexed", indexer.reindex(id));
    }
}
