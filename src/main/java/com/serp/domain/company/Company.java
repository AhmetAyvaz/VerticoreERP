package com.serp.domain.company;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "companies")
@Getter
@Setter
@NoArgsConstructor
public class Company {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "tax_number")
    private String taxNumber;

    @Column(name = "default_currency")
    private String defaultCurrency = "TRY";

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
     * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
     * "Gönderen Firma Bilgileri" bloğu için (V42). Bu alanları düzenleyen bir Kurulum ekranı
     * bu görevin kapsamı dışıdır - V42 mevcut şirket kaydını örnek/demo değerlerle seed eder. */
    private String address;
    private String phone;
    private String fax;
    private String email;
    private String website;

    @Column(name = "tax_office")
    private String taxOffice;

    @Column(name = "mersis_no")
    private String mersisNo;

    @Column(name = "trade_registry_no")
    private String tradeRegistryNo;
}
