package com.serp.web.dto.hr;

import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 237 FAZ 4 (Kişi bazlı Bordro Fişi) - kullanıcının 2026-09-17 mesajında
 * kapsama eklediği 4. sayfa: tek bir bordro satırının (bir çalışanın bir dönemdeki bordrosu)
 * yazdırılabilir/görüntülenebilir resmi fiş görünümü. `PayrollLineDto`'yu SARMALAR (hesaplama
 * kırılımı tekrar YAZILMAZ) + şirket/personel başlık bilgilerini (fiş üstündeki kimlik alanları)
 * ekler - bunlar `PayrollLineDto`'da yok çünkü liste/detay tablolarında gösterilmiyorlar.
 */
@Getter
@Setter
@NoArgsConstructor
public class PayrollPayslipDto {
    // ── Şirket (fiş başlığı) ──
    private String companyName;
    private String companyTaxNumber;
    private String companyTaxOffice;
    private String companyAddress;

    // ── Personel (fiş başlığı) ──
    private String employeeFullName;
    private String employeeTckn;
    private String employeePersonnelNo;
    private String employeeDepartment;
    private String employeeJobTitle;
    private LocalDate employeeHireDate;
    private String employeeSgkRegistrationNo;

    // ── Dönem ──
    private int periodYear;
    private int periodMonth;

    // ── Hesaplama kırılımı (salt-okunur) ──
    private PayrollLineDto line;
}
