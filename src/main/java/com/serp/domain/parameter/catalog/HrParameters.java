package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.HR;

import java.util.List;

/**
 * bkz. test.md FP-01 - HR modülü parametre kataloğu. Bu key'lerin çoğu ayrıca
 * {@code payroll_parameter_versions} tablosunda tarih-etkili tutulur; {@code PayrollService}
 * önce versiyon tablosuna, sonra {@code system_parameters}'a, sonra koda düşer (FAZ 3'te
 * {@code parameter_value}'ya birleştirilecek).
 */
final class HrParameters {

    private HrParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("HR_INCOME_TAX_BRACKETS", HR, STRING, "110000:15,230000:20,870000:27,3000000:35,999999999:40")
            .title("Gelir Vergisi Dilimleri").regex("^(\\d+:\\d+(\\.\\d+)?,)*\\d+:\\d+(\\.\\d+)?$")
            .desc("Progresif gelir vergisi dilimleri: 'kümülatifMatrahÜstSınırı:oran%' çiftleri virgülle ayrık.")
            .consumedBy("service.PayrollService", "service.SeveranceService").build(),

        of("HR_MEAL_EXEMPT_DAILY", HR, DECIMAL, "240.00").title("Yemek Yardımı Günlük İstisna").unit("TL").min("0")
            .desc("Yemek yardımı nakit günlük GV/SGK istisnası.")
            .consumedBy("service.PayrollService").build(),

        of("HR_MIN_LIVING_ALLOWANCE", HR, DECIMAL, "0").title("Asgari Ücret Gelir Vergisi İstisnası").unit("TL").min("0")
            .desc("AGİ / asgari ücret istisnası aylık tutarı (TL). (Eski motorda kullanılıyordu; yeni LegalPayrollEngine asgari-ücret istisnası kullanır.)")
            .consumedBy().build(),

        of("HR_MONTHLY_WORK_HOURS", HR, DECIMAL, "225").title("Aylık Normal Çalışma Saati").unit("saat").range("0", "400")
            .desc("Fazla mesai saatlik ücreti = aylık brüt / bu değer. Varsayılan 225 (30 gün × 7,5 saat). 0 → 225.")
            .consumedBy("service.PayrollService").build(),

        of("HR_SGK_CEILING", HR, DECIMAL, "195000").title("SGK Tavanı (Aylık)").unit("TL").min("0")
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
            .consumedBy("service.PayrollService").build()
    );
}
