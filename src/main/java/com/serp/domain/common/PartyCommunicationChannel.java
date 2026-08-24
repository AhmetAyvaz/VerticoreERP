package com.serp.domain.common;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 7 -
 * Müşteri/Tedarikçi Kaydet formunun statik tekli E-Posta/Telefon alanlarının yerine geçen genel
 * "İletişim" dinamik listesi (departman/amaç bazlı - {@link PartyContact}'ın kişi-bazlı
 * "İletişim Kişileri" listesiyle KARIŞTIRILMASIN).
 */
@Entity
@Table(name = "party_communication_channels")
@Getter
@Setter
@NoArgsConstructor
public class PartyCommunicationChannel {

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

    @Enumerated(EnumType.STRING)
    @Column(name = "contact_type", nullable = false, length = 20)
    private PartyCommunicationType contactType = PartyCommunicationType.GENEL;

    @Column(length = 150)
    private String email;

    @Column(length = 50)
    private String phone;

    @Column(name = "phone_extension", length = 10)
    private String phoneExtension;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = false;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
