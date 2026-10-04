package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ProductCommerceService;
import com.serp.service.ProductCommerceService.CommerceDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S1a - ürün özellikleri/varyant grubu/ilişkili ürünler. `/api/inventory/products` önekinde: INVENTORY.PRODUCTS RBAC'i uygulanır. */
@RestController
@RequestMapping("/api/inventory/products/{productId}/commerce")
public class ProductCommerceController {

    private final ProductCommerceService service;

    public ProductCommerceController(ProductCommerceService service) {
        this.service = service;
    }

    @GetMapping
    public CommerceDto get(@PathVariable Long productId) {
        return service.get(CurrentUser.get().companyId(), productId);
    }

    @PutMapping
    public CommerceDto save(@PathVariable Long productId, @RequestBody CommerceDto body) {
        return service.save(CurrentUser.get().companyId(), productId, body);
    }
}
