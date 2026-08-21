package com.serp.domain.common;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS.md madde 34, V15 migration. Musteri/Tedarikci coklu adres
 * altyapisi - tekil customers/suppliers.country/city/district/full_address/
 * postal_code kolonlarinin yerini alir (1:N). party_type+party_id ile
 * polimorfik olarak Customer/Supplier'a baglanir (PartyType enum).
 */
@Entity
@Table(name = "party_addresses")
@Getter
@Setter
@NoArgsConstructor
public class PartyAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 20)
    private PartyType partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "title", length = 100)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "address_type", nullable = false, length = 20)
    private AddressType addressType = AddressType.BOTH;

    @Column(name = "country", length = 100)
    private String country;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "district", length = 100)
    private String district;

    @Column(name = "neighborhood", length = 150)
    private String neighborhood;

    @Column(name = "full_address", columnDefinition = "TEXT")
    private String fullAddress;

    @Column(name = "postal_code", length = 10)
    private String postalCode;

    /** bkz. GÖREV bölüm 4.B (V22) - eski tekil `is_default` yerini alır: bir parti için AYNI ANDA
     * hem bir varsayılan Fatura Adresi hem farklı bir varsayılan Sevkiyat Adresi olabilir - artık
     * birbirinden bağımsız iki ayrı switch (bkz. PartyAddressUpsertService - her biri kendi
     * başına, WarehouseService'teki AYNI "önce temizle, sonra true'ya çek" desenle exclusive). */
    @Column(name = "is_default_billing", nullable = false)
    private Boolean isDefaultBilling = false;

    @Column(name = "is_default_shipping", nullable = false)
    private Boolean isDefaultShipping = false;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
