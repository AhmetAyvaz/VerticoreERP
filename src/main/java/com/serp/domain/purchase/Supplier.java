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

    /** bkz. PROGRESS madde 130 (test.md BUG-C-002/BUG-C-003) - optimistic locking:
     * es zamanli ikinci UPDATE ObjectOptimisticLockingFailureException -> 409 OPTIMISTIC_LOCK. */
    @Version
    @Column(nullable = false)
    private Long version;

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

    /** Vergi Dairesi bağlantısı (master_data_items.id, TAX_OFFICE). `taxOffice` metnin teknik anahtarı olarak KALIR - bu id, eşlenik tutulur. */
    @Column(name = "tax_office_id")
    private Long taxOfficeId;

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

    /** bkz. PROGRESS.md madde 36 (V16) - Gelismis DataGrid finansal/satin alma kolonlari icin. */
    @Column(length = 3)
    private String currency = "TRY";

    /** Para Birimi bağlantısı (master_data_items.id, CURRENCY). `currency` teknik anahtarı olarak KALIR. */
    @Column(name = "currency_id")
    private Long currencyId;

    @Column(name = "payment_term_days")
    private Integer paymentTermDays;

    @Column(name = "special_code", length = 50)
    private String specialCode;

    /** bkz. GÖREV bölüm 1-2 (V20) - eski serbest-metin `supplier_category` yerine {@link com.serp.domain.common.PartyGroup} FK'i. */
    @Column(name = "supplier_group_id")
    private Long supplierGroupId;

    @Column(name = "abc_class", length = 1)
    private String abcClass;

    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    @Column(name = "purchasing_owner", length = 100)
    private String purchasingOwner;

    /** bkz. PROGRESS madde 135 ([TC-SAT-081/082/087]) - KEP / MERSİS / Ticaret Sicil + MOQ. */
    @Column(name = "kep_address", length = 120)
    private String kepAddress;
    @Column(name = "mersis_no", length = 20)
    private String mersisNo;
    @Column(name = "trade_registry_no", length = 30)
    private String tradeRegistryNo;
    @Column(name = "min_order_qty", precision = 18, scale = 3)
    private java.math.BigDecimal minOrderQty;

    // Not: eski `creditLimit` alanı V56'da kaldırıldı (satın alma tarafında risk limiti kullanılmıyor).

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;
}
