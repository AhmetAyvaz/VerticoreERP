package com.serp.domain.purchase;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS.md madde 34 (V15) - adres artik burada tekil kolon degil,
 * PartyAddress (party_addresses, party_type=SUPPLIER) uzerinden coklu adres. */
@Entity
@Table(name = "suppliers")
@Getter
@Setter
@NoArgsConstructor
public class Supplier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "supplier_code", nullable = false, length = 50)
    private String supplierCode;

    @Column(name = "company_name", nullable = false)
    private String companyName;

    @Column(name = "tax_number")
    private String taxNumber;

    /** field_definitions: purchases.suppliers.form / tax_office (VKN icin zorunlu, TCKN icin degil - bkz. V11). */
    @Column(name = "tax_office", length = 100)
    private String taxOffice;

    @Column(length = 255)
    private String email;

    @Column(length = 30)
    private String phone;

    /** Faz 1'de salt-okunur, e-Fatura mukellefiyet sorgulama servisi Faz 2. */
    @Column(name = "is_efaktura_user")
    private Boolean isEfaturaUser = false;

    @Column(length = 34)
    private String iban;

    @Column(precision = 18, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;
}
