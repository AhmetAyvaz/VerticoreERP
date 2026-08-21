package com.serp.domain.common;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. GÖREV bölüm 4.A (madde 44) - Müşteri/Tedarikçi Tanımlama formundaki
 * yeni "İletişim Kişileri" bölümü (bir cari için birden fazla kişi: Finans
 * Sorumlusu, Satın Alma, Depo, Genel Müdür vb.). {@link PartyAddress} ile
 * AYNI polimorfik desen - tek tablo, {@link PartyType} ile Müşteri/
 * Tedarikçi'ye bağlanır.
 */
@Entity
@Table(name = "party_contacts")
@Getter
@Setter
@NoArgsConstructor
public class PartyContact {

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

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    /** Unvan/Görev - orn. "Finans Sorumlusu", "Satin Alma", "Depo", "Genel Mudur". Serbest metin (dropdown secenekleri UI'da sabit, ama gecmis/ozel unvanlar kaybolmasin diye kisitlanmaz). */
    @Column(name = "job_title", length = 100)
    private String jobTitle;

    @Column(length = 150)
    private String email;

    @Column(length = 50)
    private String phone;

    /** Dahili numara (bkz. GÖREV bölüm 4.A - "Telefon alani dahili numara destegi icermelidir"). */
    @Column(name = "phone_extension", length = 10)
    private String phoneExtension;

    /** bkz. GÖREV bölüm 4.A - bir parti icin en fazla BIR birincil iletisim kisisi olabilir (exclusive). */
    @Column(name = "is_primary", nullable = false)
    private Boolean isPrimary = false;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
