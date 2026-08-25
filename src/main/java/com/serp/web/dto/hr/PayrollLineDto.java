package com.serp.web.dto.hr;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C (Aylık Bordro & Maaş
 * Tahakkuk Listesi). */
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
}
