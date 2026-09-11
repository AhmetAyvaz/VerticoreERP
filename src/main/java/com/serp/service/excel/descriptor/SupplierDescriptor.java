package com.serp.service.excel.descriptor;

import com.serp.domain.common.PartyType;
import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.service.excel.ExcelLookups;
import com.serp.web.SupplierController;
import com.serp.web.dto.PartyAddressDto;
import com.serp.web.dto.PartyContactDto;
import com.serp.web.dto.SupplierDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 120 bölüm 3 - Tedarikçi Listesi Excel descriptor'ı (Müşteri deseninin simetriği). */
@Component
public class SupplierDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final SupplierController controller;
    private final ExcelLookups lookups;

    public SupplierDescriptor(SupplierController controller, ExcelLookups lookups) {
        this.controller = controller;
        this.lookups = lookups;
    }

    @Override
    public String key() {
        return "SUPPLIERS";
    }

    @Override
    public String sheetName() {
        return "Tedarikçiler";
    }

    @Override
    public int dependencyStage() {
        return 40;
    }

    @Override
    public List<ExcelColumn> columns() {
        return List.of(
                ExcelColumn.opt("Cari Kodu"),
                ExcelColumn.req("Ünvan"),
                ExcelColumn.opt("VKN/TCKN"),
                ExcelColumn.opt("Vergi Dairesi"),
                ExcelColumn.opt("E-Posta"),
                ExcelColumn.opt("Telefon"),
                ExcelColumn.opt("IBAN"),
                ExcelColumn.opt("Para Birimi"),
                ExcelColumn.opt("Vade (gün)"),
                ExcelColumn.opt("Tedarikçi Grubu (isim)"),
                ExcelColumn.opt("ABC Sınıfı"),
                ExcelColumn.opt("Tedarik Süresi (gün)"),
                ExcelColumn.opt("Satın Alma Sorumlusu"),
                ExcelColumn.opt("Özel Kod"),
                ExcelColumn.opt("Adres"),
                ExcelColumn.opt("Şehir"),
                ExcelColumn.opt("İlçe"),
                ExcelColumn.opt("Yetkili Adı"),
                ExcelColumn.opt("Yetkili Ünvanı"),
                ExcelColumn.opt("Yetkili Telefon"),
                ExcelColumn.opt("Yetkili E-Posta"),
                ExcelColumn.opt("Aktif (Evet/Hayır)"));
    }

    @Override
    public List<Map<String, String>> exportRows(Long companyId) {
        List<Map<String, String>> out = new ArrayList<>();
        for (SupplierDto d : controller.list()) {
            PartyAddressDto addr = d.getAddresses() == null ? null
                    : d.getAddresses().stream().filter(a -> Boolean.TRUE.equals(a.getIsDefaultBilling()))
                            .findFirst().orElse(d.getAddresses().stream().findFirst().orElse(null));
            PartyContactDto ct = d.getContacts() == null ? null
                    : d.getContacts().stream().filter(c -> Boolean.TRUE.equals(c.getIsPrimary()))
                            .findFirst().orElse(d.getContacts().stream().findFirst().orElse(null));
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Cari Kodu", str(d.getSupplierCode()));
            r.put("Ünvan", str(d.getCompanyName()));
            r.put("VKN/TCKN", str(d.getTaxNumber()));
            r.put("Vergi Dairesi", str(d.getTaxOffice()));
            r.put("E-Posta", str(d.getEmail()));
            r.put("Telefon", str(d.getPhone()));
            r.put("IBAN", str(d.getIban()));
            r.put("Para Birimi", str(d.getCurrency()));
            r.put("Vade (gün)", str(d.getPaymentTermDays()));
            r.put("Tedarikçi Grubu (isim)", str(d.getSupplierGroupName()));
            r.put("ABC Sınıfı", str(d.getAbcClass()));
            r.put("Tedarik Süresi (gün)", str(d.getLeadTimeDays()));
            r.put("Satın Alma Sorumlusu", str(d.getPurchasingOwner()));
            r.put("Özel Kod", str(d.getSpecialCode()));
            r.put("Adres", addr == null ? "" : str(addr.getFullAddress()));
            r.put("Şehir", addr == null ? "" : str(addr.getCity()));
            r.put("İlçe", addr == null ? "" : str(addr.getDistrict()));
            r.put("Yetkili Adı", ct == null ? "" : str(ct.getFullName()));
            r.put("Yetkili Ünvanı", ct == null ? "" : str(ct.getJobTitle()));
            r.put("Yetkili Telefon", ct == null ? "" : str(ct.getPhone()));
            r.put("Yetkili E-Posta", ct == null ? "" : str(ct.getEmail()));
            r.put("Aktif (Evet/Hayır)", yn(d.getIsActive()));
            out.add(r);
        }
        return out;
    }

    @Override
    public void importRow(Long companyId, Long userId, Map<String, String> row) {
        SupplierDto dto = new SupplierDto();
        dto.setSupplierCode(s(row, "Cari Kodu"));
        dto.setCompanyName(s(row, "Ünvan"));
        dto.setTaxNumber(s(row, "VKN/TCKN"));
        dto.setTaxOffice(s(row, "Vergi Dairesi"));
        dto.setEmail(s(row, "E-Posta"));
        dto.setPhone(s(row, "Telefon"));
        dto.setIban(s(row, "IBAN"));
        dto.setCurrency(s(row, "Para Birimi"));
        dto.setPaymentTermDays(intg(row, "Vade (gün)"));
        dto.setSupplierGroupId(lookups.partyGroupId(companyId, PartyType.SUPPLIER, s(row, "Tedarikçi Grubu (isim)")));
        dto.setAbcClass(s(row, "ABC Sınıfı"));
        dto.setLeadTimeDays(intg(row, "Tedarik Süresi (gün)"));
        dto.setPurchasingOwner(s(row, "Satın Alma Sorumlusu"));
        dto.setSpecialCode(s(row, "Özel Kod"));

        String adres = s(row, "Adres");
        if (adres != null || s(row, "Şehir") != null || s(row, "İlçe") != null) {
            PartyAddressDto a = new PartyAddressDto();
            a.setAddressType("BOTH");
            // bkz. CustomerDescriptor ile AYNI kök neden (madde 160 devam) - title kolonu
            // Excel şablonunda hiç yoktu, içe aktarılan adresler title=NULL kalıyordu.
            a.setTitle("Merkez");
            a.setFullAddress(adres);
            a.setCity(s(row, "Şehir"));
            a.setDistrict(s(row, "İlçe"));
            a.setIsDefaultBilling(true);
            a.setIsDefaultShipping(true);
            dto.setAddresses(List.of(a));
        }
        String yetkili = s(row, "Yetkili Adı");
        if (yetkili != null) {
            PartyContactDto c = new PartyContactDto();
            c.setFullName(yetkili);
            c.setJobTitle(s(row, "Yetkili Ünvanı"));
            c.setPhone(s(row, "Yetkili Telefon"));
            c.setEmail(s(row, "Yetkili E-Posta"));
            c.setIsPrimary(true);
            dto.setContacts(List.of(c));
        }
        controller.create(dto);
    }
}
