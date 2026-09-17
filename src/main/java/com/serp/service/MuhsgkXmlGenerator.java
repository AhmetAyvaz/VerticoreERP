package com.serp.service;

import com.serp.domain.company.Company;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 237 FAZ 5 (MUHSGK XML Export - kullanıcının 2026-09-17 mesajında istediği
 * "MUHSGK (Muhtasar ve Prim Hizmet Beyannamesi) XML Çıktısı"). Mimari denetimde ("bkz. hafıza
 * hr-module-comprehensive-overhaul-plan.md") bu özellik "YOK, net-yeni iş" olarak tespit edilmişti
 * - {@code TaxDeclarationService#muhtasar} yalnızca 4 toplam rakam gösteriyordu, hiçbir resmi XML
 * şeması ÜRETMİYORDU.
 *
 * <p><b>Dürüstçe belgelenmiş kapsam sınırı</b> ({@link com.serp.service.edefter.EdefterXmlGenerator}
 * İLE AYNI ilke): üretilen XML, GİB'in resmi MUHSGK XSD şemasına karşı DOĞRULANMAMIŞTIR (gerçek
 * şema dosyası bu ortamda mevcut değil). Bu, dönemin bordro verisini (kişi-bazlı SGK matrahı/primi,
 * gelir/damga vergisi kesintileri) yapısal olarak DOĞRU ve DETERMİNİSTİK bir "VertiCore MUHSGK
 * değişim formatı"nda taşır - muhasebeci/İK'nın resmi beyannameyi hazırlarken KAYNAK VERİ olarak
 * kullanmasına yöneliktir, doğrudan GİB portalına yüklenebilir bir dosya OLARAK SUNULMAZ.
 * Gerçek GİB şema eşlemesi ileride (resmi XSD sağlandığında) kod değişmeden uygulanabilir.
 */
@Component
public class MuhsgkXmlGenerator {

    public static final String GENERATOR_VERSION = "verticore-muhsgk-xml/1.0.0";
    private static final String NS = "urn:verticore:muhsgk:1.0";

    public String generate(Company company, PayrollPeriod period, List<PayrollLine> lines, Map<Long, Employee> employeesById) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<!-- DURUSTCE BELGELENMIS KAPSAM SINIRI: bu XML GIB'in resmi MUHSGK XSD semasina \n")
          .append("     karsi DOGRULANMAMISTIR - resmi beyanname hazirliginda KAYNAK VERI olarak \n")
          .append("     kullanilmak uzeredir, dogrudan GIB portaline yuklenebilir bir dosya DEGILDIR. -->\n");
        sb.append("<muhsgk:beyanname xmlns:muhsgk=\"").append(NS).append("\"")
                .append(" generatorVersion=\"").append(GENERATOR_VERSION).append("\">\n");

        sb.append("  <isveren vknTckn=\"").append(esc(company == null ? "" : company.getTaxNumber()))
                .append("\" unvan=\"").append(esc(company == null ? "" : company.getName()))
                .append("\" vergiDairesi=\"").append(esc(company == null ? "" : company.getTaxOffice()))
                .append("\"/>\n");
        sb.append("  <donem yil=\"").append(period.getPeriodYear())
                .append("\" ay=\"").append(period.getPeriodMonth()).append("\"/>\n");

        sb.append("  <ucretBordroBilgileri>\n");
        BigDecimal toplamGvMatrah = BigDecimal.ZERO;
        BigDecimal toplamGv = BigDecimal.ZERO;
        BigDecimal toplamDv = BigDecimal.ZERO;
        BigDecimal toplamSgkMatrah = BigDecimal.ZERO;
        BigDecimal toplamSgkPrimi = BigDecimal.ZERO;
        int sigortaliSayisi = 0;
        for (PayrollLine l : lines) {
            Employee e = employeesById.get(l.getEmployeeId());
            BigDecimal gvMatrah = nz(l.getIncomeTaxBase());
            BigDecimal gv = nz(l.getIncomeTax()).subtract(nz(l.getMinwageIncomeTaxExemption())).max(BigDecimal.ZERO);
            BigDecimal dv = nz(l.getStampTax()).subtract(nz(l.getMinwageStampTaxExemption())).max(BigDecimal.ZERO);
            // bkz. PayrollService#recalculateLine sınıf yorumu - "sgkEmployer" alanı adına rağmen
            // TÜM SGK payını (işçi+işveren+işsizlik, teşvik düşülmüş) taşır (361 kovası).
            BigDecimal sgkPrimi = nz(l.getSgkEmployer());
            BigDecimal sgkMatrah = nz(l.getGrossSalary());
            toplamGvMatrah = toplamGvMatrah.add(gvMatrah);
            toplamGv = toplamGv.add(gv);
            toplamDv = toplamDv.add(dv);
            toplamSgkMatrah = toplamSgkMatrah.add(sgkMatrah);
            toplamSgkPrimi = toplamSgkPrimi.add(sgkPrimi);
            sigortaliSayisi++;

            sb.append("    <sigortali tcKimlikNo=\"").append(esc(e == null ? "" : e.getTckn()))
                    .append("\" adSoyad=\"").append(esc(e == null ? "#" + l.getEmployeeId() : e.getFullName()))
                    .append("\" sgkSicilNo=\"").append(esc(e == null ? "" : e.getSgkRegistrationNo()))
                    .append("\">\n");
            sb.append("      <primGunSayisi>").append(scale2(l.getWorkedDays())).append("</primGunSayisi>\n");
            sb.append("      <sgkPrimiMatrahi>").append(scale2(sgkMatrah)).append("</sgkPrimiMatrahi>\n");
            sb.append("      <sgkPrimiToplam>").append(scale2(sgkPrimi)).append("</sgkPrimiToplam>\n");
            sb.append("      <gelirVergisiMatrahi>").append(scale2(gvMatrah)).append("</gelirVergisiMatrahi>\n");
            sb.append("      <kesilenGelirVergisi>").append(scale2(gv)).append("</kesilenGelirVergisi>\n");
            sb.append("      <kesilenDamgaVergisi>").append(scale2(dv)).append("</kesilenDamgaVergisi>\n");
            sb.append("    </sigortali>\n");
        }
        sb.append("  </ucretBordroBilgileri>\n");

        sb.append("  <toplamlar sigortaliSayisi=\"").append(sigortaliSayisi).append("\"")
                .append(" sgkPrimiMatrahi=\"").append(scale2(toplamSgkMatrah)).append("\"")
                .append(" sgkPrimiToplam=\"").append(scale2(toplamSgkPrimi)).append("\"")
                .append(" gelirVergisiMatrahi=\"").append(scale2(toplamGvMatrah)).append("\"")
                .append(" kesilenGelirVergisi=\"").append(scale2(toplamGv)).append("\"")
                .append(" kesilenDamgaVergisi=\"").append(scale2(toplamDv)).append("\"")
                .append(" toplamStopaj=\"").append(scale2(toplamGv.add(toplamDv))).append("\"/>\n");

        sb.append("</muhsgk:beyanname>\n");
        return sb.toString();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String scale2(BigDecimal v) {
        return nz(v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
