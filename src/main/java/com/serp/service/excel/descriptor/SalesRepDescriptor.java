package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.web.SalesRepresentativeController;
import com.serp.web.dto.CreateSalesRepresentativeRequest;
import com.serp.web.dto.SalesRepresentativeDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 120 bölüm 3 - Plasiyer (Satış Temsilcisi) Listesi Excel descriptor'ı. */
@Component
public class SalesRepDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final SalesRepresentativeController controller;

    public SalesRepDescriptor(SalesRepresentativeController controller) {
        this.controller = controller;
    }

    @Override
    public String key() {
        return "SALES_REPS";
    }

    @Override
    public String sheetName() {
        return "Plasiyerler";
    }

    @Override
    public int dependencyStage() {
        return 40;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.opt("Kod"),
                ExcelColumn.req("Ad"),
                ExcelColumn.req("Soyad"),
                ExcelColumn.opt("TC Kimlik No"),
                ExcelColumn.opt("Çalışma Türü (INTERNAL/EXTERNAL)"),
                ExcelColumn.opt("Telefon"),
                ExcelColumn.opt("E-Posta"),
                ExcelColumn.opt("Bölge"),
                ExcelColumn.opt("Prim Oranı (%)"),
                ExcelColumn.opt("Aktif (Evet/Hayır)"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (SalesRepresentativeDto d : controller.list()) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Kod", str(d.getCode()));
            r.put("Ad", str(d.getFirstName()));
            r.put("Soyad", str(d.getLastName()));
            r.put("TC Kimlik No", str(d.getNationalId()));
            r.put("Çalışma Türü (INTERNAL/EXTERNAL)", str(d.getEmploymentType()));
            r.put("Telefon", str(d.getPhone()));
            r.put("E-Posta", str(d.getEmail()));
            r.put("Bölge", str(d.getRegion()));
            r.put("Prim Oranı (%)", str(d.getCommissionRate()));
            r.put("Aktif (Evet/Hayır)", yn(d.getIsActive()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        CreateSalesRepresentativeRequest req = new CreateSalesRepresentativeRequest();
        req.setCode(s(row, "Kod"));
        req.setFirstName(s(row, "Ad"));
        req.setLastName(s(row, "Soyad"));
        req.setNationalId(s(row, "TC Kimlik No"));
        req.setEmploymentType(sOr(row, "Çalışma Türü (INTERNAL/EXTERNAL)", "INTERNAL"));
        req.setPhone(s(row, "Telefon"));
        req.setEmail(s(row, "E-Posta"));
        req.setRegion(s(row, "Bölge"));
        req.setCommissionRate(dec(row, "Prim Oranı (%)"));
        Boolean active = bool(row, "Aktif (Evet/Hayır)");
        req.setIsActive(active == null ? Boolean.TRUE : active);
        controller.create(req);
    }
}
