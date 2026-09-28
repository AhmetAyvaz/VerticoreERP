package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.HR;

import java.util.List;

/**
 * bkz. test.md FP-01 - HR modülü parametre kataloğu. Bu key'lerin çoğu ayrıca
 * {@code parameter_value} tablosunda COMPANY kapsamlı tarih-dilimleri olarak tutulur (asgari
 * ücret / SGK tavanı / GV dilimleri yıl ortasında değişebildiğinden); {@code PayrollService}
 * {@code ParameterResolver} ile önce tarih-dilimine, sonra {@code system_parameters}'a, sonra
 * koda düşer (FAZ 3'te eski {@code payroll_parameter_versions} tablosu buraya birleştirildi).
 */
final class HrParameters {

    private HrParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("HR_INCOME_TAX_BRACKETS", HR, STRING, "190000:15,400000:20,1500000:27,5300000:35,999999999:40")
            .title("Gelir Vergisi Dilimleri").regex("^(\\d+:\\d+(\\.\\d+)?,)*\\d+:\\d+(\\.\\d+)?$")
            .desc("Progresif gelir vergisi dilimleri: 'kümülatifMatrahÜstSınırı:oran%' çiftleri virgülle ayrık.")
            .consumedBy("service.PayrollService", "service.SeveranceService").build(),

        of("HR_MEAL_EXEMPT_DAILY", HR, DECIMAL, "240.00").title("Yemek Yardımı Günlük İstisna").unit("TL").min("0")
            .desc("Yemek yardımı nakit günlük GV/SGK istisnası.")
            .consumedBy("service.PayrollService").build(),

        of("HR_OVERTIME_RATE_50", HR, DECIMAL, "1.5").title("Fazla Mesai Çarpanı (%50 zamlı)").unit("kat").range("1", "5")
            .desc("Yasal parametre: fazla çalışma saat ücreti = normal saat ücreti × bu çarpan (4857 sayılı İş Kanunu m.41: %50 zam → 1,5).")
            .consumedBy("service.PayrollService").build(),

        of("HR_OVERTIME_RATE_100", HR, DECIMAL, "2.0").title("Fazla Mesai Çarpanı (%100 zamlı)").unit("kat").range("1", "5")
            .desc("Yasal parametre: %100 zamlı (ör. genel tatil çalışması, İş Kanunu m.47) saat ücreti çarpanı; varsayılan 2,0.")
            .consumedBy("service.PayrollService").build(),

        of("HR_MONTHLY_WORK_HOURS", HR, DECIMAL, "225").title("Aylık Normal Çalışma Saati").unit("saat").range("0", "400")
            .desc("Fazla mesai saatlik ücreti = aylık brüt / bu değer. Varsayılan 225 (30 gün × 7,5 saat). 0 → 225.")
            .consumedBy("service.PayrollService").build(),

        of("HR_SGK_CEILING", HR, DECIMAL, "297270.00").title("SGK Tavanı (Aylık)").unit("TL").min("0")
            .desc("Aylık SGK prime esas kazanç tavanı (TL). 0 → tavan uygulanmaz.")
            .consumedBy("service.PayrollService").build(),

        of("HR_SGK_EMPLOYEE_RATE", HR, DECIMAL, "14").title("SGK İşçi Payı Oranı").unit("%").range("0", "100")
            .desc("SGK işçi payı (SGK primi %14 + işsizlik %1'in prim kısmı). Brüt maaştan kesilir.")
            .consumedBy("service.PayrollService").build(),

        of("HR_SGK_INCENTIVE_DEFAULT_RATE", HR, DECIMAL, "5").title("SGK Teşviki Varsayılan Oran").unit("%").range("0", "100")
            .desc("SGK teşviki için varsayılan işveren SGK indirim oranı.")
            .consumedBy("service.PayrollService").build(),

        of("HR_STAMP_TAX_RATE", HR, DECIMAL, "0.759").title("Damga Vergisi Oranı").unit("%").range("0", "100")
            .desc("Damga vergisi oranı (brüt üzerinden binde 7,59). 0 → damga vergisi kesilmez.")
            .consumedBy("service.PayrollService", "service.SeveranceService").build(),

        of("HR_TRANSPORT_EXEMPT_DAILY", HR, DECIMAL, "126.00").title("Yol Yardımı Günlük İstisna").unit("TL").min("0")
            .desc("Yol yardımı günlük GV istisnası.")
            .consumedBy("service.PayrollService").build(),

        of("HR_UNPAID_LEAVE_TYPES", HR, STRING, "UCRETSIZ,HASTALIK_RAPORU").title("Ücretsiz / Kesinti Yaratan İzin Türleri")
            .desc("Bordroda eksik gün kesintisi yaratan izin türü kodları (virgülle ayrık). Listede olmayan izinler ücretli sayılır.")
            .consumedBy("service.PayrollService").build(),

        // ── FAZ 3 (§0): eski payroll_parameter_versions'tan katalog'a alınan yıl-bazlı bordro key'leri ──
        of("HR_MIN_WAGE_GROSS", HR, DECIMAL, "33030.00").title("Asgari Ücret (Brüt Aylık)").unit("TL").min("0")
            .desc("Aylık brüt asgari ücret. Yıl/ara-dönem değişimleri Yıl-Bazlı Bordro Parametreleri ekranından tarih-dilimli yönetilir.")
            .consumedBy("service.PayrollService").build(),

        of("HR_SGK_EMPLOYER_RATE", HR, DECIMAL, "20.75").title("SGK İşveren Payı Oranı").unit("%").range("0", "100")
            .desc("SGK işveren primi oranı (%). 5 puanlık hazine indirimi ve teşvikler ayrı uygulanır.")
            .consumedBy("service.PayrollService").build(),

        of("HR_UNEMPLOYMENT_EMPLOYEE_RATE", HR, DECIMAL, "1").title("İşsizlik Sigortası İşçi Payı").unit("%").range("0", "100")
            .desc("İşsizlik sigortası işçi payı oranı (%). Brüt maaştan kesilir.")
            .consumedBy("service.PayrollService").build(),

        of("HR_UNEMPLOYMENT_EMPLOYER_RATE", HR, DECIMAL, "2").title("İşsizlik Sigortası İşveren Payı").unit("%").range("0", "100")
            .desc("İşsizlik sigortası işveren payı oranı (%).")
            .consumedBy("service.PayrollService").build(),

        of("HR_BES_RATE", HR, DECIMAL, "3").title("BES Otomatik Katılım Oranı").unit("%").range("0", "100")
            .desc("Bireysel Emeklilik otomatik katılım kesinti oranı (%). Brüt üzerinden; yalnız otomatik katılıma tabi personelde.")
            .consumedBy("service.PayrollService").build(),

        of("HR_SEVERANCE_CEILING", HR, DECIMAL, "73729.87").title("Kıdem Tazminatı Tavanı").unit("TL").min("0")
            .desc("Kıdem tazminatı yıllık tavanı (TL). 0 → tavan uygulanmaz. Ara-dönem değişimleri Yıl-Bazlı Bordro Parametreleri ekranından yönetilir.")
            .consumedBy("service.SeveranceService").build()
    );
}
