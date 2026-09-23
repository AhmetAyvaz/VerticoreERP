package com.serp.web;

import com.serp.domain.inventory.ProductKitComponent;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.security.CurrentUser;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-DEPO-011]) - set/paket ürün BOM tanımı. */
@RestController
@RequestMapping("/api/inventory/products/{kitProductId}/components")
public class ProductKitController {

    private final ProductKitComponentRepository repository;

    public ProductKitController(ProductKitComponentRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<ProductKitComponent> list(@PathVariable Long kitProductId) {
        return repository.findByCompanyIdAndKitProductId(CurrentUser.get().companyId(), kitProductId);
    }

    @PutMapping
    @Transactional
    public List<ProductKitComponent> replace(@PathVariable Long kitProductId, @RequestBody List<ProductKitComponent> components) {
        Long companyId = CurrentUser.get().companyId();
        repository.deleteByCompanyIdAndKitProductId(companyId, kitProductId);
        // Silmeler yeniden eklemeden önce yazılmalı - IDENTITY kimlikte INSERT hemen çalışır, türetilmiş silme ise flush'a
        // kadar bekler; aynı anahtar yeniden kaydedilince tekil kısıt çakışıyordu (madde 242 kapanış planı adım 11).
        repository.flush();
        for (ProductKitComponent c : components) {
            c.setId(null);
            c.setCompanyId(companyId);
            c.setKitProductId(kitProductId);
            repository.save(c);
        }
        return repository.findByCompanyIdAndKitProductId(companyId, kitProductId);
    }
}
