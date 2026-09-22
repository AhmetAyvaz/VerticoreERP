package com.serp.domain.purchase;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "purchase_invoices")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseInvoice {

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

    @Column(name = "invoice_number", nullable = false, length = 50)
    private String invoiceNumber;

    @Column(name = "supplier_id")
    private Long supplierId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DocumentStatus status = DocumentStatus.DRAFT;

    /** bkz. GÖREV bölüm 11 (madde 63) - "Reddet" (Onay Bekliyor -&gt; Taslak) gerekçesi. */
    @Column(name = "approval_rejection_reason", columnDefinition = "TEXT")
    private String approvalRejectionReason;

    /** bkz. GÖREV bölüm 7 (madde 46) - Gelen e-Fatura GİB simülasyon durumu (V24'te eklendi,
     * satış tarafındaki {@code Invoice.efaturaStatus} ile SİMETRİK). */
    @Enumerated(EnumType.STRING)
    @Column(name = "efatura_status", length = 20)
    private EfaturaStatus efaturaStatus = EfaturaStatus.NONE;

    /** bkz. kullanicinin "GİB'e Gönder... gerçek UBL-TR XML" talimati (V65) - satis tarafindaki
     * Invoice.efaturaProvider/efaturaUuid/efaturaSendError/efaturaSentAt ile SİMETRİK (onceden
     * bu alanlarin alis faturasi karsiligi hic yoktu). */
    @Column(name = "efatura_provider", length = 30)
    private String efaturaProvider;

    @Column(name = "efatura_uuid", length = 100)
    private String efaturaUuid;

    /** bkz. PROGRESS madde 153 — GİB Şematron uyumlu kanonik fatura seri no'su (satış
     * {@code Invoice.gibInvoiceNumber} ile SİMETRİK). */
    @Column(name = "gib_invoice_number", length = 20)
    private String gibInvoiceNumber;

    /** bkz. PROGRESS madde 153 — İADE tipli alış faturasında iade edilen orijinal faturanın id'si
     * (satış {@code Invoice.originalInvoiceId} ile SİMETRİK). */
    @Column(name = "original_invoice_id")
    private Long originalInvoiceId;

    @Column(name = "efatura_send_error", columnDefinition = "TEXT")
    private String efaturaSendError;

    @Column(name = "efatura_sent_at")
    private LocalDateTime efaturaSentAt;

    @Column(name = "net_total", precision = 18, scale = 2)
    private BigDecimal netTotal;

    @Column(name = "vat_total", precision = 18, scale = 2)
    private BigDecimal vatTotal;

    @Column(name = "grand_total", precision = 18, scale = 2)
    private BigDecimal grandTotal;

    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - alış tarafında ÖTV toplamı (maliyete dahil). */
    @Column(name = "special_tax_total", precision = 18, scale = 2, nullable = false)
    private BigDecimal specialTaxTotal = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - alıcı sorumlu sıfatıyla tevkif ettiği
     * toplam KDV (2 No.lu KDV Beyannamesi; yevmiyede 360.03'e). */
    @Column(name = "withholding_tax_total", precision = 18, scale = 2, nullable = false)
    private BigDecimal withholdingTaxTotal = BigDecimal.ZERO;

    /** field_definitions: purchases.invoices.form / invoice_profile, invoice_type, waybill_number, order_number, contract_number (bkz. V11). */
    @Column(name = "invoice_profile", length = 30)
    private String invoiceProfile;

    @Column(name = "invoice_type", length = 30)
    private String invoiceType;
/** Fatura Tipi bağlantısı (master_data_items.id, INVOICE_TYPE). `invoiceType` teknik anahtarı olarak KALIR. */
    @Column(name = "invoice_type_id")
    private Long invoiceTypeId;

    @Column(name = "waybill_number", length = 50)
    private String waybillNumber;

    /** bkz. GÖREV bölüm 4 (madde 48) - bkz. Invoice.waybillDate ile AYNI. */
    @Column(name = "waybill_date")
    private LocalDate waybillDate;

    @Column(name = "order_number", length = 50)
    private String orderNumber;

    @Column(name = "contract_number", length = 50)
    private String contractNumber;

    /** bkz. PROGRESS.md madde 39 (V18) - field_definitions: purchases.invoices.form / currency, notes. */
    @Column(length = 3)
    private String currency = "TRY";

    /** Para Birimi bağlantısı (master_data_items.id, CURRENCY). `currency` teknik anahtarı olarak KALIR. */
    @Column(name = "currency_id")
    private Long currencyId;

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm D - {@link
     * com.serp.domain.sales.Invoice#exchangeRate} İLE AYNI alan/amaç (satış tarafındaki parite
     * eksikliği) - belge para birimi TL değilse fatura tarihindeki TCMB satış kuru snapshot'ı. */
    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    /** bkz. Invoice.paymentStatus/remainingBalance ile AYNI (V48, InvoicePaymentStatusService). */
    @Column(name = "payment_status", length = 10, nullable = false)
    private String paymentStatus = "ACIK";

    @Column(name = "remaining_balance", precision = 18, scale = 2, nullable = false)
    private BigDecimal remainingBalance = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme": elle girilmiş bir taslağın,
     * günler sonra gelen gerçek e-Fatura ile (kullanıcı onayıyla) AYNI kayda birleştirildiğini
     * işaretler - sealed olduktan sonra kalemler GİB verisiyle birebir olduğundan tam
     * salt-okunurdur (bkz. PurchaseInvoiceController#update guard). */
    @Column(name = "sealed_from_inbound_document_id")
    private Long sealedFromInboundDocumentId;

    @Column(name = "sealed_at")
    private LocalDateTime sealedAt;

    @Column(name = "sealed_by")
    private Long sealedBy;

    @OneToMany(mappedBy = "purchaseInvoice", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PurchaseInvoiceItem> items = new ArrayList<>();

    /** bkz. PROGRESS madde 114 bölüm 4.3 - bkz. Invoice.journalWarning (persist EDİLMEZ). */
    @Transient
    private String journalWarning;
}
