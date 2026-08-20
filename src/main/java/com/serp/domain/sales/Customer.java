package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "customers")
@Getter
@Setter
@NoArgsConstructor
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "customer_code", nullable = false, length = 50)
    private String customerCode;

    @Column(name = "company_name", nullable = false)
    private String companyName;

    @Column(name = "tax_number")
    private String taxNumber;

    /** field_definitions: sales.customers.form / tax_office (VKN icin zorunlu, TCKN icin degil - bkz. V11). */
    @Column(name = "tax_office", length = 100)
    private String taxOffice;

    @Column(length = 100)
    private String country;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String district;

    @Column(name = "full_address", columnDefinition = "TEXT")
    private String fullAddress;

    @Column(length = 255)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(length = 34)
    private String iban;

    @Column(name = "postal_code", length = 10)
    private String postalCode;

    /** Faz 1'de salt-okunur, e-Fatura mukellefiyet sorgulama servisi Faz 2. */
    @Column(name = "is_efaktura_user")
    private Boolean isEfaturaUser = false;

    @Column(name = "risk_limit", precision = 18, scale = 2)
    private BigDecimal riskLimit = BigDecimal.ZERO;

    /** field_definitions: sales.customers.form / plasiyer_kodu. */
    @Column(name = "salesman_code", length = 50)
    private String salesmanCode;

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
