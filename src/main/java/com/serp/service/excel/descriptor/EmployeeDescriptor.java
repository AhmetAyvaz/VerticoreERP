package com.serp.service.excel.descriptor;

import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.web.EmployeeController;
import com.serp.web.dto.hr.EmployeeDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. ISLETME_KURULUM_BULGULARI.md madde 43 - Personel Listesi'nde Excel içe/dışa aktarma
 * yoktu, toplu personel girişi yalnızca ~30 alanlı tekil formdan yapılabiliyordu. Diğer ana veri
 * ekranlarıyla (Müşteri/Ürün vb.) TUTARLI şekilde, yalnızca özlük formunun ZORUNLU/sık kullanılan
 * alanları kolon olarak sunulur (SGK/BES/teşvik gibi ileri alanlar formdan elle tamamlanır).
 */
@Component
public class EmployeeDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final EmployeeController controller;

    public EmployeeDescriptor(EmployeeController controller) {
        this.controller = controller;
    }

    @Override
    public String key() {
        return "EMPLOYEES";
    }

    @Override
    public String sheetName() {
        return "Personel";
    }

    @Override
    public int dependencyStage() {
        return 40;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.opt("Personel No"),
                ExcelColumn.req("Ad Soyad"),
                ExcelColumn.opt("TC Kimlik No"),
                ExcelColumn.opt("IBAN"),
                ExcelColumn.opt("Departman"),
                ExcelColumn.opt("Unvan"),
                ExcelColumn.opt("Çalışma Türü (Tam Zamanlı/Yarı Zamanlı/Stajyer)"),
                ExcelColumn.req("İşe Giriş Tarihi (gg.aa.yyyy)"),
                ExcelColumn.opt("Net Maaş"),
                ExcelColumn.opt("Telefon"),
                ExcelColumn.opt("E-Posta"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (EmployeeDto d : controller.list()) {
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Personel No", str(d.getPersonnelNo()));
            r.put("Ad Soyad", str(d.getFullName()));
            r.put("TC Kimlik No", str(d.getTckn()));
            r.put("IBAN", str(d.getIban()));
            r.put("Departman", str(d.getDepartment()));
            r.put("Unvan", str(d.getJobTitle()));
            r.put("Çalışma Türü (Tam Zamanlı/Yarı Zamanlı/Stajyer)", str(d.getEmploymentType()));
            r.put("İşe Giriş Tarihi (gg.aa.yyyy)", d.getHireDate() == null ? "" : trDate(d.getHireDate()));
            r.put("Net Maaş", str(d.getBaseNetSalary()));
            r.put("Telefon", str(d.getPhone()));
            r.put("E-Posta", str(d.getEmail()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        EmployeeDto dto = new EmployeeDto();
        dto.setPersonnelNo(s(row, "Personel No"));
        dto.setFullName(s(row, "Ad Soyad"));
        dto.setTckn(s(row, "TC Kimlik No"));
        dto.setIban(s(row, "IBAN"));
        dto.setDepartment(s(row, "Departman"));
        dto.setJobTitle(s(row, "Unvan"));
        dto.setEmploymentType(employmentType(s(row, "Çalışma Türü (Tam Zamanlı/Yarı Zamanlı/Stajyer)")));
        dto.setHireDate(trDateParse(row, "İşe Giriş Tarihi (gg.aa.yyyy)"));
        dto.setBaseNetSalary(dec(row, "Net Maaş"));
        dto.setPhone(s(row, "Telefon"));
        dto.setEmail(s(row, "E-Posta"));
        controller.create(dto);
    }

    private static String employmentType(String v) {
        if (v == null) {
            return "TAM_ZAMANLI";
        }
        String t = v.trim().toLowerCase(java.util.Locale.forLanguageTag("tr"));
        if (t.startsWith("yarı")) {
            return "YARI_ZAMANLI";
        }
        if (t.startsWith("staj")) {
            return "STAJYER";
        }
        return "TAM_ZAMANLI";
    }

    private static String trDate(java.time.LocalDate d) {
        return d.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
    }

    private static java.time.LocalDate trDateParse(Map<String, String> row, String header) {
        String v = s(row, header);
        if (v == null) {
            return null;
        }
        try {
            return java.time.LocalDate.parse(v, java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
        } catch (Exception e) {
            throw new IllegalArgumentException("Tarih okunamadı (" + header + "): " + v);
        }
    }
}
