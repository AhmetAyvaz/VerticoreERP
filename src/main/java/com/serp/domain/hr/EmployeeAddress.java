package com.serp.domain.hr;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
 * bölüm 2.A (V50). `PartyAddress`'in (Müşteri/Tedarikçi, madde 34/44) küçük, personel-özgü
 * karşılığı - {@link com.serp.service.EmployeeAddressUpsertService}nin "ana Personel Kaydet
 * isteğinin payload'ı içinde (`addresses`) gönderilip TEK transaction'da upsert edilir"
 * deseni {@code PartyAddressUpsertService} ile BİREBİR AYNI.
 */
@Entity
@Table(name = "employee_addresses")
@Getter
@Setter
@NoArgsConstructor
public class EmployeeAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "address_type", nullable = false, length = 20)
    private EmployeeAddressType addressType = EmployeeAddressType.EV;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String district;

    @Column(name = "full_address", columnDefinition = "TEXT")
    private String fullAddress;

    @Column(length = 30)
    private String phone;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = false;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
