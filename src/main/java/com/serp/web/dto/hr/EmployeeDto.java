package com.serp.web.dto.hr;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.A (Personel Listesi). */
@Getter
@Setter
public class EmployeeDto {
    private Long id;
    private String employeeNo;
    /** bkz. UI Standardizasyon turu - {@link #employeeNo}/sgkRegistrationNo'dan bağımsız, opsiyonel. */
    private String personnelNo;
    private String fullName;
    private String tckn;
    private String iban;
    private String department;
    private String jobTitle;
    private String employmentType;
    private LocalDate hireDate;
    private LocalDate terminationDate;
    /** bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
     * bölüm 4 (V50) - yalnızca terminate isteğinde (request) kullanılır. */
    private String terminationReason;
    private String status;
    private BigDecimal baseNetSalary;
    // bkz. PROGRESS madde 132 FAZ A - yasal bordro özlük
    private String salaryType;
    private BigDecimal grossSalary;
    private Integer disabilityDegree;
    private String besStatus;
    private String sgkRegistrationNo;
    private String maritalStatus;
    private Integer childCount;
    private Boolean spouseWorking;
    private java.time.LocalDate birthDate;
    private String gender;
    private String occupationCode;
    // bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-001] / [TC-BORDRO-012/013/014])
    private String costCenterCode;
    private BigDecimal mealAllowanceDaily;
    private BigDecimal transportAllowanceDaily;
    private String sgkIncentiveCode;
    private String sgkExitCode;
    private BigDecimal privatePensionRate;
    private String phone;
    private String email;
    /** bkz. GÖREV bölüm 2.A (V50) - Personel Sayfası "İletişim & Adres Bilgileri" - tam sayfa
     * formun tek POST/PUT payload'ında (Customer/PartyAddress ile AYNI desen) taşınır. */
    private List<EmployeeAddressDto> addresses = new ArrayList<>();
    /** Salt-okunur (yalnızca yanıtta) - GÖREV bölüm 3.A KPI kartı "İzinli / Raporlu Personel"
     * için: bugün onaylı bir izni kapsayan personelde true. */
    private Boolean onLeaveToday;
    /** Salt-okunur - GÖREV bölüm 3.B "Hak Ediş ve Bakiye Kontrolü" için: bu yılki kalan yıllık
     * izin bakiyesi. */
    private Integer remainingAnnualLeaveDays;
}
