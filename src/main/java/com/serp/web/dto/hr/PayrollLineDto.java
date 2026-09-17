package com.serp.web.dto.hr;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C + PROGRESS madde 132 FAZ A
 * ([TC-BORDRO-001/002/005/011]) - yasal bordro bileşenleri (brütten hesap). */
@Getter
@Setter
public class PayrollLineDto {
    private Long id;
    private Long payrollPeriodId;
    private Long employeeId;
    /** Salt-okunur - N+1 önleyici personel adı/departman çözümü. */
    private String employeeName;
    private String department;
    private BigDecimal netSalary;
    private BigDecimal overtimeBonus;
    private BigDecimal sgkEmployer;
    private BigDecimal taxWithholding;
    private BigDecimal advanceDeduction;
    private BigDecimal missingDayDeduction;
    private BigDecimal netPayable;
    private BigDecimal employerCost;
    /** Salt-okunur - "Banka EFT Listesi" için. */
    private String iban;

    // ── PROGRESS madde 132 FAZ A - yasal bordro kırılımı ──
    private BigDecimal grossSalary;
    private BigDecimal sgkEmployee;
    private BigDecimal unemploymentEmployee;
    private BigDecimal unemploymentEmployer;
    private BigDecimal incomeTaxBase;
    private BigDecimal incomeTaxBaseCumulative;
    private BigDecimal incomeTax;
    private BigDecimal stampTax;
    private BigDecimal minwageIncomeTaxExemption;
    private BigDecimal minwageStampTaxExemption;
    private BigDecimal disabilityDeduction;
    private BigDecimal besDeduction;
    private BigDecimal garnishmentDeduction;
    private BigDecimal privateInsuranceDeduction;
    private BigDecimal bonus;
    private BigDecimal workedDays;
    private BigDecimal missingDays;
    private String missingDayReasonCode;
    private BigDecimal overtime50Hours;
    private BigDecimal overtime100Hours;
    private BigDecimal overtimeAmount;
    // bkz. UI Standardizasyon turu (İK modülü Faz 1) - bu 3 alan motor tarafında zaten
    // hesaplanıyordu (bkz. PayrollService#recalculateLine) ama DTO'ya hiç kopyalanmadığından
    // frontend'e ULAŞMIYORDU - canlı denetimde bulunan bulgu, artık dönem detay sayfasında gösterilir.
    private BigDecimal mealAllowance;
    private BigDecimal transportAllowance;
    private BigDecimal sgkIncentiveAmount;
    // bkz. PROGRESS madde 237 FAZ 3 - Genelleştirilmiş Kazanç/Kesinti Kalemi sistemi: bu satıra
    // eklenmiş ad-hoc kalemler (İkramiye, Erzak Yardımı vb. - Yemek/Yol'un aksine personel
    // kartına değil DOĞRUDAN bu satıra bağlı).
    private List<PayrollLineItemDto> items;
}
