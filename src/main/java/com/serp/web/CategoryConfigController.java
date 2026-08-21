package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.CategoryService;
import com.serp.web.dto.CategoryDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. GÖREV bölüm 3.B.2 - Ürün Kartı ve Fatura/İrsaliye ürün seçim
 * ekranlarındaki Autocomplete/Cascader için salt-okunur, yalnızca-AKTİF
 * kategori listesi (tam yol etiketiyle) - {@link FieldConfigController}/
 * {@link MasterDataConfigController} ile aynı "config" deseni. `/api/inventory/**`
 * ÖNEKİNDE DEĞİL - INVENTORY EDIT/VIEW izni olmayan bir Satış/Satın Alma
 * kullanıcısının bile fatura/irsaliye formunda ürün-kategori filtrelemesini
 * (ve ProductForm'daki kategori seçimini) kullanabilmesi için kasıtlı
 * olarak açık.
 */
@RestController
public class CategoryConfigController {

    private final CategoryService categoryService;

    public CategoryConfigController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping("/api/config/categories")
    public List<CategoryDto> listActive() {
        return categoryService.listActive(CurrentUser.get().companyId());
    }
}
