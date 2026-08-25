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
}
