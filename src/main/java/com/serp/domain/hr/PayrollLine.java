package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C - "Tahakkuk Formülü":
 * <pre>
 * Brüt İşveren Maliyeti = Net Maaş + Yasal SGK İşveren Payı + Gelir/Damga Vergisi
 * Ödenecek Net Tutar    = Net Maaş + Ek Mesai + Prim - Avans Kesintisi - Eksik Gün Kesintisi
 * </pre>
 * bkz. {@link com.serp.service.PayrollService#recalculateLine} - GÖREV'in "Brüt İşveren
 * Maliyeti" formülü LİTERAL uygulanırsa (Ek Mesai'yi saymadan VE Avans/Eksik Gün'ü hiç
 * düşmeden Net Maaş üzerinden) "[⚡ Finansa Tahakkuk Ettir]"in ürettiği Yevmiye Fişi
 * DENGESİZ olurdu (izole ortamda gerçek veriyle doğrulanmış bir hata - bkz. PROGRESS.md).
 * Bu ERP'de {@code employerCost} = {@code netPayable} + {@code sgkEmployer} + {@code
 * taxWithholding} olarak hesaplanır - Avans (önceden ödenmiş) ve Eksik Gün (hiç
 * ödenmeyecek) kesintileri işveren maliyetinin DIŞINDA tutulur, bu sayede Yevmiye Fişi
 * (Borç 770.01 = Alacak 335.01+361.01+360.01) HER ZAMAN, yapısal olarak dengelidir.
 */
@Entity
@Table(name = "payroll_lines")
@Getter
@Setter
@NoArgsConstructor
public class PayrollLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payroll_period_id", nullable = false)
    private Long payrollPeriodId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "net_salary", precision = 18, scale = 2, nullable = false)
    private BigDecimal netSalary = BigDecimal.ZERO;

    @Column(name = "overtime_bonus", precision = 18, scale = 2, nullable = false)
    private BigDecimal overtimeBonus = BigDecimal.ZERO;

    @Column(name = "sgk_employer", precision = 18, scale = 2, nullable = false)
    private BigDecimal sgkEmployer = BigDecimal.ZERO;

    @Column(name = "tax_withholding", precision = 18, scale = 2, nullable = false)
    private BigDecimal taxWithholding = BigDecimal.ZERO;

    @Column(name = "advance_deduction", precision = 18, scale = 2, nullable = false)
    private BigDecimal advanceDeduction = BigDecimal.ZERO;

    /** bkz. sınıf yorumu ve GÖREV bölüm 3.B "Bordro Etkisi" - ONAYLANMIŞ UCRETSIZ/
     * HASTALIK_RAPORU izinlerinden bu dönem için OTOMATİK hesaplanır (bkz. PayrollService). */
    @Column(name = "missing_day_deduction", precision = 18, scale = 2, nullable = false)
    private BigDecimal missingDayDeduction = BigDecimal.ZERO;

    @Column(name = "net_payable", precision = 18, scale = 2, nullable = false)
    private BigDecimal netPayable = BigDecimal.ZERO;

    @Column(name = "employer_cost", precision = 18, scale = 2, nullable = false)
    private BigDecimal employerCost = BigDecimal.ZERO;

    // ── bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-001/002/005]) - yasal bordro bileşenleri ──
    @Column(name = "gross_salary", precision = 18, scale = 2, nullable = false)
    private BigDecimal grossSalary = BigDecimal.ZERO;
    @Column(name = "sgk_employee", precision = 18, scale = 2, nullable = false)
    private BigDecimal sgkEmployee = BigDecimal.ZERO;
    @Column(name = "unemployment_employee", precision = 18, scale = 2, nullable = false)
    private BigDecimal unemploymentEmployee = BigDecimal.ZERO;
    @Column(name = "unemployment_employer", precision = 18, scale = 2, nullable = false)
    private BigDecimal unemploymentEmployer = BigDecimal.ZERO;
    @Column(name = "income_tax_base", precision = 18, scale = 2, nullable = false)
    private BigDecimal incomeTaxBase = BigDecimal.ZERO;
    @Column(name = "income_tax_base_cumulative", precision = 18, scale = 2, nullable = false)
    private BigDecimal incomeTaxBaseCumulative = BigDecimal.ZERO;
    @Column(name = "income_tax", precision = 18, scale = 2, nullable = false)
    private BigDecimal incomeTax = BigDecimal.ZERO;
    @Column(name = "stamp_tax", precision = 18, scale = 2, nullable = false)
    private BigDecimal stampTax = BigDecimal.ZERO;
    @Column(name = "minwage_income_tax_exemption", precision = 18, scale = 2, nullable = false)
    private BigDecimal minwageIncomeTaxExemption = BigDecimal.ZERO;
    @Column(name = "minwage_stamp_tax_exemption", precision = 18, scale = 2, nullable = false)
    private BigDecimal minwageStampTaxExemption = BigDecimal.ZERO;
    @Column(name = "disability_deduction", precision = 18, scale = 2, nullable = false)
    private BigDecimal disabilityDeduction = BigDecimal.ZERO;
    @Column(name = "bes_deduction", precision = 18, scale = 2, nullable = false)
    private BigDecimal besDeduction = BigDecimal.ZERO;
    @Column(name = "garnishment_deduction", precision = 18, scale = 2, nullable = false)
    private BigDecimal garnishmentDeduction = BigDecimal.ZERO;
    @Column(name = "private_insurance_deduction", precision = 18, scale = 2, nullable = false)
    private BigDecimal privateInsuranceDeduction = BigDecimal.ZERO;
    @Column(name = "meal_allowance", precision = 18, scale = 2, nullable = false)
    private BigDecimal mealAllowance = BigDecimal.ZERO;
    @Column(name = "transport_allowance", precision = 18, scale = 2, nullable = false)
    private BigDecimal transportAllowance = BigDecimal.ZERO;
    @Column(name = "bonus", precision = 18, scale = 2, nullable = false)
    private BigDecimal bonus = BigDecimal.ZERO;
    @Column(name = "sgk_incentive_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal sgkIncentiveAmount = BigDecimal.ZERO;
    // bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" (SGK_ISVEREN rolü): işverenin
    // KENDİ SGK katkısı (LegalPayrollEngine.Breakdown#sgkEmployer) bugüne kadar hiç persiste
    // edilmiyordu, yalnızca `sgkEmployer` alanının (adına rağmen İŞÇİ+İŞVEREN+İŞSİZLİK toplamını
    // taşıyan "361 kovası") İÇİNE karışıp kayboluyordu.
    @Column(name = "sgk_employer_share", precision = 18, scale = 2, nullable = false)
    private BigDecimal sgkEmployerShare = BigDecimal.ZERO;
    @Column(name = "worked_days", precision = 5, scale = 2, nullable = false)
    private BigDecimal workedDays = new BigDecimal("30");
    @Column(name = "missing_days", precision = 5, scale = 2, nullable = false)
    private BigDecimal missingDays = BigDecimal.ZERO;
    @Column(name = "missing_day_reason_code", length = 5)
    private String missingDayReasonCode;
    @Column(name = "overtime_50_hours", precision = 8, scale = 2, nullable = false)
    private BigDecimal overtime50Hours = BigDecimal.ZERO;
    @Column(name = "overtime_100_hours", precision = 8, scale = 2, nullable = false)
    private BigDecimal overtime100Hours = BigDecimal.ZERO;
    @Column(name = "overtime_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal overtimeAmount = BigDecimal.ZERO;
}
