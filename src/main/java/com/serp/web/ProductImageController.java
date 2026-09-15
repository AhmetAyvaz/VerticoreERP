package com.serp.web;

import com.serp.domain.inventory.ProductImage;
import com.serp.security.CurrentUser;
import com.serp.service.ProductImageService;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 11 - Ürün çoklu resim REST API. `/api/inventory/**`
 * önekinde olduğundan {@link RbacGuardInterceptor} standart INVENTORY modül RBAC'ini uygular.
 */
@RestController
@RequestMapping("/api/inventory/products/{productId}/images")
public class ProductImageController {

    private final ProductImageService service;

    public ProductImageController(ProductImageService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProductImage> list(@PathVariable Long productId) {
        return service.list(CurrentUser.get().companyId(), productId);
    }

    @PostMapping
    @Transactional
    public ProductImage add(@PathVariable Long productId, @RequestBody Map<String, String> body) {
        return service.add(CurrentUser.get().companyId(), productId, body.get("imageDataUri"));
    }

    @DeleteMapping("/{imageId}")
    @Transactional
    public void delete(@PathVariable Long productId, @PathVariable Long imageId) {
        service.delete(CurrentUser.get().companyId(), imageId);
    }

    @PutMapping("/{imageId}/primary")
    @Transactional
    public void setPrimary(@PathVariable Long productId, @PathVariable Long imageId) {
        service.setPrimary(CurrentUser.get().companyId(), imageId);
    }

    @PutMapping("/reorder")
    @Transactional
    public void reorder(@PathVariable Long productId, @RequestBody Map<String, List<Long>> body) {
        service.reorder(CurrentUser.get().companyId(), productId, body.getOrDefault("orderedImageIds", List.of()));
    }
}
