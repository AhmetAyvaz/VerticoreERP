package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.service.excel.ExcelLookups;
import com.serp.web.CategoryController;
import com.serp.web.dto.CategoryDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 120 bölüm 3 - Kategori İlişki Listesi Excel descriptor'ı. */
@Component
public class CategoryDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final CategoryController controller;
    private final ExcelLookups lookups;

    public CategoryDescriptor(CategoryController controller, ExcelLookups lookups) {
        this.controller = controller;
        this.lookups = lookups;
    }

    @Override
    public String key() {
        return "CATEGORIES";
    }

    @Override
    public String sheetName() {
        return "Kategoriler";
    }

    @Override
    public int dependencyStage() {
        return 35;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.req("Kategori Adı"),
                ExcelColumn.opt("Kod"),
                ExcelColumn.opt("Üst Kategori (isim)"),
                ExcelColumn.opt("Durum (Aktif/Pasif)"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (CategoryDto d : controller.list()) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Kategori Adı", str(d.getName()));
            r.put("Kod", str(d.getCode()));
            r.put("Üst Kategori (isim)", lookups.categoryName(companyId, d.getParentId()));
            r.put("Durum (Aktif/Pasif)", Boolean.FALSE.equals(d.getStatus()) ? "Pasif" : "Aktif");
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        CategoryDto dto = new CategoryDto();
        dto.setName(s(row, "Kategori Adı"));
        dto.setCode(s(row, "Kod"));
        dto.setParentId(lookups.categoryId(companyId, s(row, "Üst Kategori (isim)")));
        String durum = s(row, "Durum (Aktif/Pasif)");
        dto.setStatus(durum == null || !durum.toLowerCase(java.util.Locale.forLanguageTag("tr")).startsWith("p"));
        controller.create(dto);
    }
}
