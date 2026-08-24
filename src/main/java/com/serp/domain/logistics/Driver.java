package com.serp.domain.logistics;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
 * Architecture" master prompt bölüm 6 - Şoför Kartı Yönetimi ve e-İrsaliye Oto-Doldurma
 * Modülü. İrsaliye formundaki "Şoför Seç" dropdown'ının veri kaynağıdır.
 */
@Entity
@Table(name = "drivers")
@Getter
@Setter
@NoArgsConstructor
public class Driver {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "driver_full_name", nullable = false, length = 100)
    private String driverFullName;

    /** TC vatandaşı için 11 haneli TCKN (MOD11), yabancı için alfanümerik pasaport no. */
    @Column(name = "driver_national_id", nullable = false, length = 20)
    private String driverNationalId;

    /** Boşluksuz, büyük harf formatlanarak saklanır (bkz. DriverService#sanitizePlate). */
    @Column(name = "default_plate", nullable = false, length = 15)
    private String defaultPlate;

    @Enumerated(EnumType.STRING)
    @Column(name = "carrier_type", nullable = false, length = 10)
    private CarrierType carrierType;

    @Column(name = "carrier_title", nullable = false, length = 150)
    private String carrierTitle;

    /** SIRKET->10 haneli VKN, SAHIS->11 haneli TCKN (bkz. DriverService VKN Validation Guard). */
    @Column(name = "carrier_tax_or_national_id", nullable = false, length = 11)
    private String carrierTaxOrNationalId;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;
}
