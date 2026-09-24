package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.web.DriverController;
import com.serp.web.dto.DriverDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 120 bölüm 3 - Şoför Listesi Excel descriptor'ı. */
@Component
public class DriverDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final DriverController controller;

    public DriverDescriptor(DriverController controller) {
        this.controller = controller;
    }

    @Override
    public String key() {
        return "DRIVERS";
    }

    @Override
    public String sheetName() {
        return "Şoförler";
    }

    @Override
    public int dependencyStage() {
        return 30;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.req("Ad Soyad"),
                ExcelColumn.req("TC Kimlik No"),
                ExcelColumn.req("Varsayılan Plaka"),
                ExcelColumn.req("Taşıyıcı Tipi (Şirket/SAHIS)"),
                ExcelColumn.req("Taşıyıcı Ünvanı"),
                ExcelColumn.req("Taşıyıcı VKN/TCKN"),
                ExcelColumn.opt("Aktif (Evet/Hayır)"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (DriverDto d : controller.list()) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Ad Soyad", str(d.getDriverFullName()));
            r.put("TC Kimlik No", str(d.getDriverNationalId()));
            r.put("Varsayılan Plaka", str(d.getDefaultPlate()));
            r.put("Taşıyıcı Tipi (Şirket/SAHIS)", str(d.getCarrierType()));
            r.put("Taşıyıcı Ünvanı", str(d.getCarrierTitle()));
            r.put("Taşıyıcı VKN/TCKN", str(d.getCarrierTaxOrNationalId()));
            r.put("Aktif (Evet/Hayır)", yn(d.getIsActive()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        DriverDto dto = new DriverDto();
        dto.setDriverFullName(s(row, "Ad Soyad"));
        dto.setDriverNationalId(s(row, "TC Kimlik No"));
        dto.setDefaultPlate(s(row, "Varsayılan Plaka"));
        dto.setCarrierType(s(row, "Taşıyıcı Tipi (Şirket/SAHIS)"));
        dto.setCarrierTitle(s(row, "Taşıyıcı Ünvanı"));
        dto.setCarrierTaxOrNationalId(s(row, "Taşıyıcı VKN/TCKN"));
        Boolean active = bool(row, "Aktif (Evet/Hayır)");
        dto.setIsActive(active == null ? Boolean.TRUE : active);
        controller.create(dto);
    }
}
