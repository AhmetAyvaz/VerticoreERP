package com.serp.domain.common;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 6 -
 * Müşteri/Tedarikçi Kaydet formunun statik tekli "Banka IBAN Numarası" alanının yerine geçen
 * "Banka Bilgileri" dinamik listesi. {@link PartyContact} ile AYNI polimorfik desen.
 */
@Entity
@Table(name = "party_bank_accounts")
@Getter
@Setter
@NoArgsConstructor
public class PartyBankAccount {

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

    @Column(name = "bank_name", nullable = false, length = 150)
    private String bankName;

    @Column(name = "branch_code", length = 20)
    private String branchCode;

    @Column(nullable = false, length = 34)
    private String iban;

    @Column(name = "account_holder_name", length = 150)
    private String accountHolderName;

    @Column(length = 3)
    private String currency = "TRY";

    @Column(name = "swift_bic", length = 11)
    private String swiftBic;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = false;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
