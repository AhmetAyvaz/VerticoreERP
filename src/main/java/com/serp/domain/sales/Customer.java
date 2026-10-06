package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS.md madde 34 (V15) - adres artik burada tekil kolon degil,
 * PartyAddress (party_addresses, party_type=CUSTOMER) uzerinden coklu adres. */
@Entity
@Table(name = "customers")
@Getter
@Setter
@NoArgsConstructor
public class Customer {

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

    @Column(name = "customer_code", nullable = false, length = 50)
    private String customerCode;

    @Column(name = "company_name", nullable = false)
    private String companyName;

    @Column(name = "tax_number")
    private String taxNumber;

    /** field_definitions: sales.customers.form / tax_office (VKN icin zorunlu, TCKN icin degil - bkz. V11). */
    @Column(name = "tax_office", length = 100)
    private String taxOffice;

    /** Vergi Dairesi bağlantısı (master_data_items.id, TAX_OFFICE). `taxOffice` metnin teknik anahtarı olarak KALIR - bu id, eşlenik tutulur. */
    @Column(name = "tax_office_id")
    private Long taxOfficeId;

    @Column(length = 255)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(length = 34)
    private String iban;

    /** Faz 1'de salt-okunur, e-Fatura mukellefiyet sorgulama servisi Faz 2. */
    @Column(name = "is_efaktura_user")
    private Boolean isEfaturaUser = false;

    @Column(name = "risk_limit", precision = 18, scale = 2)
    private BigDecimal riskLimit = BigDecimal.ZERO;

    /** bkz. PROGRESS Faz T / T6b - vitrinde bildirilen çek/senetlerin ortalama vadesi (gün) bunu aşamaz; boş = sınırsız. */
    @Column(name = "max_cheque_term_days")
    private Integer maxChequeTermDays;

    /** field_definitions: sales.customers.form / plasiyer_kodu. */
    @Column(name = "salesman_code", length = 50)
    private String salesmanCode;

    @Column(precision = 18, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO;

    /** bkz. PROGRESS.md madde 36 (V16) - Gelismis DataGrid finansal kolonlari icin. */
    @Column(length = 3)
    private String currency = "TRY";

    /** Para Birimi bağlantısı (master_data_items.id, CURRENCY). `currency` teknik anahtarı olarak KALIR. */
    @Column(name = "currency_id")
    private Long currencyId;

    @Column(name = "payment_term_days")
    private Integer paymentTermDays;

    /** bkz. GÖREV bölüm 1-2 (V20) - eski serbest-metin `customer_group` yerine {@link com.serp.domain.common.PartyGroup} FK'i. */
    @Column(name = "customer_group_id")
    private Long customerGroupId;

    @Column(name = "special_code", length = 50)
    private String specialCode;

    /** bkz. PROGRESS madde 135 ([TC-SAT-081/082/087]) - KEP / MERSİS / Ticaret Sicil / e-Arşiv. */
    @Column(name = "kep_address", length = 120)
    private String kepAddress;
    @Column(name = "commercial_message_consent", nullable = false)
    private Boolean commercialMessageConsent = Boolean.FALSE;
    @Column(name = "commercial_message_consent_date")
    private java.time.LocalDate commercialMessageConsentDate;
    @Column(name = "kvkk_notice_date")
    private java.time.LocalDate kvkkNoticeDate;
    @Column(name = "mersis_no", length = 20)
    private String mersisNo;
    @Column(name = "trade_registry_no", length = 30)
    private String tradeRegistryNo;
    @Column(name = "is_earsiv_user", nullable = false)
    private Boolean isEarsivUser = false;
    /** bkz. PROGRESS madde 135 ([TC-FIYAT-003/004]) - varsayılan fiyat listesi + bölge/kanal boyutu. */
    @Column(name = "default_price_list_id")
    private Long defaultPriceListId;
    @Column(name = "region_code", length = 30)
    private String regionCode;
    @Column(name = "sales_channel", length = 30)
    private String salesChannel;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** Nihai Tüketici (perakende) varsayılan carisi: POS/gün sonu ve müşterisiz perakende faturada kullanılır; şirket başına tek. */
    @Column(name = "retail_default", nullable = false)
    private Boolean retailDefault = false;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;
}
