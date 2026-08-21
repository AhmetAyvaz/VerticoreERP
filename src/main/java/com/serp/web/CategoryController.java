package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.CategoryService;
import com.serp.web.dto.CategoryDto;
import com.serp.web.dto.CategoryRollupDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. GÖREV bölüm 3 (STOK &gt; Kurulum &gt; Kategori İlişki Listesi).
 * `/api/inventory/**` önekinde olduğu için {@link RbacGuardInterceptor}
 * standart INVENTORY modül RBAC'ini (diğer tüm Stok uç noktalarıyla
 * aynı VIEW/EDIT seviyeleri) otomatik uygular - bu ekran için PRD'de
 * (GÖREV bölüm 2.A'nın aksine) ayrı bir ADMIN/MANAGER kısıtı istenmedi.
 */
@RestController
@RequestMapping("/api/inventory/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public List<CategoryDto> list() {
        return categoryService.list(CurrentUser.get().companyId());
    }

    @PostMapping
    public ResponseEntity<CategoryDto> create(@RequestBody CategoryDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(categoryService.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public CategoryDto update(@PathVariable Long id, @RequestBody CategoryDto request) {
        return categoryService.update(CurrentUser.get().companyId(), id, request);
    }

    /** bkz. GÖREV bölüm 3.B.1 (Drag&Drop) - Duzenle formundaki Ana Kategori dropdown'u da PUT ile ayni yolu kullanabilir; bu, Tree View'daki gercek surukle-birak icin ayri, minimal bir uc noktadir. */
    @PutMapping("/{id}/reparent")
    public CategoryDto reparent(@PathVariable Long id, @RequestBody Map<String, Long> request) {
        return categoryService.reparent(CurrentUser.get().companyId(), id, request.get("parentId"));
    }

    @PutMapping("/{id}/status")
    public CategoryDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        boolean status = Boolean.TRUE.equals(request.get("status"));
        return categoryService.setStatus(CurrentUser.get().companyId(), id, status);
    }

    @GetMapping("/{id}/rollup")
    public CategoryRollupDto rollup(@PathVariable Long id) {
        return categoryService.rollup(CurrentUser.get().companyId(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        categoryService.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
