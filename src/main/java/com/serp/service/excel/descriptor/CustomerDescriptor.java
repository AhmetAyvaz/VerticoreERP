package com.serp.service.excel.descriptor;

import com.serp.domain.common.PartyType;
import com.serp.service.excel.ExcelColumn;
import com.serp.service.excel.ExcelEntityDescriptor;
import com.serp.service.excel.ExcelLookups;
import com.serp.web.CustomerController;
import com.serp.web.dto.CustomerDto;
import com.serp.web.dto.PartyAddressDto;
import com.serp.web.dto.PartyContactDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 120 bölüm 3 - Müşteri Listesi Excel descriptor'ı. Tüm skaler alanlar +
 * varsayılan fatura adresi + birincil yetkili kişi DÜZ kolon olarak. Çok-kardinaliteli nested
 * (N adres/kişi/banka) bu turda kapsam dışı - yalnızca birincil/varsayılan.
 */
@Component
public class CustomerDescriptor extends AbstractExcelDescriptor implements ExcelEntityDescriptor {

    private final CustomerController controller;
    private final ExcelLookups lookups;

    public CustomerDescriptor(CustomerController controller, ExcelLookups lookups) {
        this.controller = controller;
        this.lookups = lookups;
    }

    @Override
    public String key() {
        return "CUSTOMERS";
    }

    @Override
    public String sheetName() {
        return "Müşteriler";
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
                ExcelColumn.opt("Risk Limiti"),
                ExcelColumn.opt("Plasiyer Kodu"),
                ExcelColumn.opt("Müşteri Grubu (isim)"),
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
        for (CustomerDto d : controller.list()) {
            PartyAddressDto addr = d.getAddresses() == null ? null
                    : d.getAddresses().stream().filter(a -> Boolean.TRUE.equals(a.getIsDefaultBilling()))
                            .findFirst().orElse(d.getAddresses().stream().findFirst().orElse(null));
            PartyContactDto ct = d.getContacts() == null ? null
                    : d.getContacts().stream().filter(c -> Boolean.TRUE.equals(c.getIsPrimary()))
                            .findFirst().orElse(d.getContacts().stream().findFirst().orElse(null));
            Map<String, String> r = new LinkedHashMap<>();
            r.put("Cari Kodu", str(d.getCustomerCode()));
            r.put("Ünvan", str(d.getCompanyName()));
            r.put("VKN/TCKN", str(d.getTaxNumber()));
            r.put("Vergi Dairesi", str(d.getTaxOffice()));
            r.put("E-Posta", str(d.getEmail()));
            r.put("Telefon", str(d.getPhone()));
            r.put("IBAN", str(d.getIban()));
            r.put("Para Birimi", str(d.getCurrency()));
            r.put("Vade (gün)", str(d.getPaymentTermDays()));
            r.put("Risk Limiti", str(d.getRiskLimit()));
            r.put("Plasiyer Kodu", str(d.getSalesmanCode()));
            r.put("Müşteri Grubu (isim)", str(d.getCustomerGroupName()));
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
        CustomerDto dto = new CustomerDto();
        dto.setCustomerCode(s(row, "Cari Kodu"));
        dto.setCompanyName(s(row, "Ünvan"));
        dto.setTaxNumber(s(row, "VKN/TCKN"));
        dto.setTaxOffice(s(row, "Vergi Dairesi"));
        dto.setEmail(s(row, "E-Posta"));
        dto.setPhone(s(row, "Telefon"));
        dto.setIban(s(row, "IBAN"));
        dto.setCurrency(s(row, "Para Birimi"));
        dto.setPaymentTermDays(intg(row, "Vade (gün)"));
        dto.setRiskLimit(dec(row, "Risk Limiti"));
        dto.setSalesmanCode(s(row, "Plasiyer Kodu"));
        dto.setCustomerGroupId(lookups.partyGroupId(companyId, PartyType.CUSTOMER, s(row, "Müşteri Grubu (isim)")));
        dto.setSpecialCode(s(row, "Özel Kod"));

        String adres = s(row, "Adres");
        if (adres != null || s(row, "Şehir") != null || s(row, "İlçe") != null) {
            PartyAddressDto a = new PartyAddressDto();
            a.setAddressType("BOTH");
            // bkz. kullanıcının "carinin VKN'sini neden güncelleyemiyorum" sorusu (madde 160
            // devam) - GERÇEK KÖK NEDEN: bu descriptor'ın Excel şablonunda "Adres Başlığı"
            // kolonu hiç yoktu, bu yüzden içe aktarılan HER müşterinin adresi title=NULL
            // kalıyordu (204/210 mevcut müşteride tespit edildi - manuel doldurulan geriye
            // dönük backfill'lendi). CustomerFormPage.tsx'in kendi kaydet doğrulaması
            // (Adres Başlığı ZORUNLU) bu yüzden Excel'den gelen HERHANGİ bir müşteriyi
            // düzenleyip kaydetmeyi sessizce (VKN'yle alakasız görünen bir hatayla)
            // engelliyordu. Sabit "Merkez" varsayılanı - kullanıcı istediğinde formdan değiştirebilir.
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
