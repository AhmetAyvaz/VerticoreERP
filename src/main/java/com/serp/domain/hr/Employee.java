package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING GELİŞTİRME SPESİFİKASYONU" master
 * prompt bölüm 3.A (Personel Listesi / Özlük Yönetimi). "İşten Çıkarma (Soft-Delete Guard)" -
 * bu tablo üzerinde HİÇBİR yerde DELETE çalıştırılmaz (grep ile doğrulanabilir - {@link
 * com.serp.service.EmployeeService} yalnızca {@code status} alanını {@link EmployeeStatus#TERMINATED}e
 * çeker); bu, {@code stock_movements} tablosunun immutability trigger'ıyla (bkz. V46) AYNI
 * ilkenin - "asla fiziksel silme, yalnızca durum değişikliği" - personel kayıtlarına uygulanmış
 * hali.
 */
@Entity
@Table(name = "employees")
@Getter
@Setter
@NoArgsConstructor
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. PROGRESS madde 131 (test.md GAP-16) - eşzamanlı düzenleme koruması. */
    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "employee_no", nullable = false, length = 30)
    private String employeeNo;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    /** bkz. sınıf yorumu - "TC No & IBAN Validasyonu": 11 hane + MOD11 (bkz. {@code
     * TcknValidator}, DriverService'teki AYNI utility). */
    @Column(length = 11)
    private String tckn;

    /** bkz. GÖREV bölüm 3.A - "IBAN alanı TR formatı maskesi içermelidir". Bu ERP'de IBAN
     * MOD97 doğrulaması BİLİNÇLİ olarak devre dışı (bkz. PROGRESS.md madde 72 "IBAN Bypass") -
     * yalnızca giriş MASKESİ/formatlaması eklenir, checksum doğrulaması YENİDEN AÇILMAZ. */
    @Column(length = 34)
    private String iban;

    @Column(length = 100)
    private String department;

    @Column(name = "job_title", length = 100)
    private String jobTitle;

    /** bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master prompt -
     * eskiden {@code EmploymentType} Java enum'uydu (TAM_ZAMANLI/YARI_ZAMANLI/STAJYER SABİT);
     * artık `master_data_items` (kategori: HR_EMPLOYMENT_TYPE, bkz. V49) tarafından beslenen,
     * kullanıcının Kurulum ekranından yönetebileceği bir kod (Hibrit/Uzaktan gibi YENİ türler
     * kod DEĞİŞİKLİĞİ olmadan eklenebilir) - {@code InvoiceProfile}/{@code PaymentType} ile
     * AYNI "serbest String + master data kategori" deseni. DB kolonu (V47) zaten düz VARCHAR(20)
     * olduğundan (hiçbir CHECK/enum kısıtı yoktu) migration GEREKMEDİ, yalnızca Java tipi
     * değişti. Kod DEĞERLERİ (V49 seed'i) BİLİNÇLİ olarak eski enum adlarının AYNISI
     * (TAM_ZAMANLI/YARI_ZAMANLI/STAJYER) - mevcut kayıtlarda hiçbir veri taşıma/dönüşüm
     * GEREKMEDİ. */
    @Column(name = "employment_type", nullable = false, length = 20)
    private String employmentType = "TAM_ZAMANLI";

    @Column(name = "hire_date", nullable = false)
    private LocalDate hireDate;

    @Column(name = "termination_date")
    private LocalDate terminationDate;

    /** bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
     * bölüm 4 (V50) - "İşten Çıkar" onay popup'ı artık tarih İLE BİRLİKTE bir neden de alır. */
    @Column(name = "termination_reason", columnDefinition = "TEXT")
    private String terminationReason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmployeeStatus status = EmployeeStatus.ACTIVE;

    /** Sözleşmeli aylık net maaş - bordro dönemi oluşturulurken satırın varsayılan
     * {@code netSalary}si buradan gelir (satır bazında sonradan değiştirilebilir). */
    @Column(name = "base_net_salary", precision = 18, scale = 2, nullable = false)
    private BigDecimal baseNetSalary = BigDecimal.ZERO;

    @Column(length = 30)
    private String phone;

    @Column(length = 150)
    private String email;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
