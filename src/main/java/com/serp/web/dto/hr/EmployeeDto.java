package com.serp.web.dto.hr;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.A (Personel Listesi). */
@Getter
@Setter
public class EmployeeDto {
    private Long id;
    private String employeeNo;
    private String fullName;
    private String tckn;
    private String iban;
    private String department;
    private String jobTitle;
    private String employmentType;
    private LocalDate hireDate;
    private LocalDate terminationDate;
    private String status;
    private BigDecimal baseNetSalary;
    private String phone;
    private String email;
    /** Salt-okunur (yalnızca yanıtta) - GÖREV bölüm 3.A KPI kartı "İzinli / Raporlu Personel"
     * için: bugün onaylı bir izni kapsayan personelde true. */
    private Boolean onLeaveToday;
    /** Salt-okunur - GÖREV bölüm 3.B "Hak Ediş ve Bakiye Kontrolü" için: bu yılki kalan yıllık
     * izin bakiyesi. */
    private Integer remainingAnnualLeaveDays;
}
