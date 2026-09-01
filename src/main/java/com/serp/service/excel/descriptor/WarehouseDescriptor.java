package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.web.WarehouseController;
import com.serp.web.dto.WarehouseDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 120 bölüm 3 - Depo Listesi Excel descriptor'ı. */
@Component
public class WarehouseDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final WarehouseController controller;

    public WarehouseDescriptor(WarehouseController controller) {
        this.controller = controller;
    }

    @Override
    public String key() {
        return "WAREHOUSES";
    }

    @Override
    public String sheetName() {
        return "Depolar";
    }

    @Override
    public int dependencyStage() {
        return 30;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.opt("Depo Kodu"),
                ExcelColumn.req("Depo Adı"),
                ExcelColumn.opt("Depo Tipi (FIXED/MOBILE/VIRTUAL)"),
                ExcelColumn.opt("Adres"),
                ExcelColumn.opt("Sorumlu Adı"),
                ExcelColumn.opt("Sorumlu Telefon"),
                ExcelColumn.opt("Sorumlu E-Posta"),
                ExcelColumn.opt("Varsayılan (Evet/Hayır)"),
                ExcelColumn.opt("Aktif (Evet/Hayır)"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (WarehouseDto d : controller.list()) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Depo Kodu", str(d.getWarehouseCode()));
            r.put("Depo Adı", str(d.getWarehouseName()));
            r.put("Depo Tipi (FIXED/MOBILE/VIRTUAL)", str(d.getWarehouseType()));
            r.put("Adres", str(d.getAddress()));
            r.put("Sorumlu Adı", str(d.getResponsibleName()));
            r.put("Sorumlu Telefon", str(d.getResponsiblePhone()));
            r.put("Sorumlu E-Posta", str(d.getResponsibleEmail()));
            r.put("Varsayılan (Evet/Hayır)", yn(d.getIsDefault()));
            r.put("Aktif (Evet/Hayır)", yn(d.getIsActive()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        WarehouseDto dto = new WarehouseDto();
        dto.setWarehouseCode(s(row, "Depo Kodu"));
        dto.setWarehouseName(s(row, "Depo Adı"));
        dto.setWarehouseType(s(row, "Depo Tipi (FIXED/MOBILE/VIRTUAL)"));
        dto.setAddress(s(row, "Adres"));
        dto.setResponsibleName(s(row, "Sorumlu Adı"));
        dto.setResponsiblePhone(s(row, "Sorumlu Telefon"));
        dto.setResponsibleEmail(s(row, "Sorumlu E-Posta"));
        dto.setIsDefault(bool(row, "Varsayılan (Evet/Hayır)"));
        Boolean active = bool(row, "Aktif (Evet/Hayır)");
        dto.setIsActive(active == null ? Boolean.TRUE : active);
        controller.create(dto);
    }
}
