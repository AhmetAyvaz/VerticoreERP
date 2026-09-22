package com.serp.domain.finance;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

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

    /** bkz. PROGRESS madde 114 bölüm 1 - Numaratör Yönetimi'nden dinamik üretilen fiş no
     * (TAH-{YYYY}-000001). Numaratör tanımlı değilse NULL kalır (graceful) ve liste ekranı
     * kaydı #<id> ile gösterir. */
    @Column(name = "payment_number", length = 50)
    private String paymentNumber;

    /** bkz. PROGRESS madde 114 bölüm 3 - "Cari Bakiyeden Fatura Kapama (Mahsup)" ile üretilen
     * Payment kaydı; nakit akışı YOKTUR (cashBankAccountId=null), yalnızca cari bakiye ve
     * fatura kapama etkisi vardır. */
    @Column(name = "is_balance_offset", nullable = false)
    private Boolean isBalanceOffset = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", length = 20)
    private FinancePaymentType paymentType;

    /** field_definitions: finance.transactions.form / payment_method (NAKIT/KREDI_KARTI/HAVALE_EFT/CEK_SENET). */
    @Column(name = "payment_method", length = 20)
    private String paymentMethod;
/** Ödeme Yöntemi bağlantısı (master_data_items.id, PAYMENT_TYPE). `paymentMethod` teknik anahtarı olarak KALIR. */
    @Column(name = "payment_method_id")
    private Long paymentMethodId;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", length = 10)
    private PartyType partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "cash_bank_account_id")
    private Long cashBankAccountId;

    /** Nakit tahsilat/odemede ve HAVALE komisyonsuz senaryoda Brut == amount; Kredi
     * Karti/POS ve masrafli Havale/EFT'de bu alan NET (hesaba geçen/hesaptan cikan)
     * tutardir - bkz. GOREV bolum 2 "Strict Math Guard". */
    @Column(precision = 18, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    /** bkz. AUDIT_REPORT.md bulgu 1.1 "kur farkı" - dövizli bir faturaya eşleştiğinde carinin
     * (120/320) GERÇEKTEN azaltıldığı/arttırıldığı tutar `amount`den FARKLI olabilir (bkz.
     * PaymentController#resolveKurFarkiAdjustment - booked TL tutarı kullanılır, `amount` ise
     * GERÇEKTE hareket eden kasa/banka tutarını taşımaya devam eder). Null ise `amount` ile
     * AYNIDIR (kur farkı yoksa) - {@link com.serp.web.PaymentController#cancel} bu alanı
     * `amount` yerine kullanarak cari bakiyeyi TAM DOĞRU tersine çevirir. */
    @Column(name = "party_applied_amount", precision = 18, scale = 2)
    private BigDecimal partyAppliedAmount;

    @Column(name = "matched_invoice_id")
    private Long matchedInvoiceId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** ACTIVE / CANCELLED - bkz. GOREV bolum 5 "Iptal/Reversal Istisnasi Guard". */
    @Column(length = 20)
    private String status = "ACTIVE";

    /** Bu kayit BASKA bir odemenin Iptal/Ters Kaydi ise o odemenin id'si. */
    @Column(name = "reversal_of_payment_id")
    private Long reversalOfPaymentId;

    /** Bu odemenin urettigi otomatik Yevmiye Fisi (izlenebilirlik icin). */
    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "gross_amount", precision = 18, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "commission_amount", precision = 18, scale = 2)
    private BigDecimal commissionAmount;

    @Column(name = "commission_vat_amount", precision = 18, scale = 2)
    private BigDecimal commissionVatAmount;

    @Column(name = "bank_fee_amount", precision = 18, scale = 2)
    private BigDecimal bankFeeAmount;

    @Column(name = "bank_fee_vat_amount", precision = 18, scale = 2)
    private BigDecimal bankFeeVatAmount;

    @Column(name = "bank_fee_vat_rate", precision = 7, scale = 4)
    private BigDecimal bankFeeVatRate;

    @Column(name = "reference_no", length = 50)
    private String referenceNo;

    @Column(name = "counterparty_iban", length = 34)
    private String counterpartyIban;

    /** bkz. GOREV bolum 6 - "Idempotency-Key dogrulamasi zorunlu". */
    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm E - seçilen Kasa/Banka/POS
     * hesabının kendi para birimi (hesap TRY dışıysa, `amount`/`grossAmount`/`commissionAmount`/
     * `bankFeeAmount` bu para biriminde tutulur - {@link CashBankAccount#getCurrentBalance}'ın
     * NATIVE para birimi kabul edilmesiyle AYNI ilke, bkz. FxRevaluationService). */
    @Column(length = 3)
    private String currency = "TRY";

    /** bkz. Bölüm E - `currency` TRY değilse, ödeme tarihindeki TCMB satış kuru snapshot'ı
     * ({@link com.serp.domain.sales.Invoice#exchangeRate} ile AYNI desen) - carinin TL karşılığı
     * ve yevmiye fişi tutarları bu kurla hesaplanır (bkz. PaymentController#computeAmounts). */
    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;
}
