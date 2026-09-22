package com.serp.domain.sales;

import com.serp.domain.common.DocumentSource;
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
@Table(name = "invoices")
@Getter
@Setter
@NoArgsConstructor
public class Invoice {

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

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", length = 20)
    private PaymentType paymentType;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DocumentStatus status = DocumentStatus.DRAFT;

    /** bkz. GÖREV bölüm 11 (madde 63) - "Reddet" (Onay Bekliyor -&gt; Taslak) gerekçesi. */
    @Column(name = "approval_rejection_reason", columnDefinition = "TEXT")
    private String approvalRejectionReason;

    @Column(name = "net_total", precision = 18, scale = 2)
    private BigDecimal netTotal;

    @Column(name = "vat_total", precision = 18, scale = 2)
    private BigDecimal vatTotal;

    @Column(name = "grand_total", precision = 18, scale = 2)
    private BigDecimal grandTotal;

    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - belgedeki kalemlerin toplam tevkif KDV'si.
     * {@code grandTotal} bu tutarı İÇERMEZ değil - grand tam KDV'li; tevkif kısmı satıcı tarafından
     * tahsil edilmez / alıcı tarafından beyan edilir. Yevmiye ve UBL bu alanı kullanır. */
    @Column(name = "withholding_tax_total", precision = 18, scale = 2, nullable = false)
    private BigDecimal withholdingTaxTotal = BigDecimal.ZERO;

    // ── bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-046/096/107], [TC-FIYAT-002]) ──
    /** GİB istisna gerekçe kodu (fatura tipi ISTISNA/IHRACAT iken). */
    @Column(name = "tax_exemption_reason_code", length = 10)
    private String taxExemptionReasonCode;
    @Column(name = "tax_exemption_reason", columnDefinition = "TEXT")
    private String taxExemptionReason;
    /** Belge para birimi TL değilse fatura tarihindeki TCMB satış kuru snapshot'ı. */
    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;
    /** Belge (dip) iskontosu - tüm kalemlere orantılı yansır (kalem iskontolarına EK). */
    @Column(name = "header_discount_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal headerDiscountAmount = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 143 FAZ 3 - eşiği geçince otomatik uygulanan sepet (BASKET) kampanyası
     * ve onun belge-geneli indirim tutarı (KDV-oranı gruplarına orantılı dağıtılmış). Özet kartında
     * "Sepet Kampanya İndirimi" satırı bu alanı gösterir. */
    @Column(name = "basket_campaign_id")
    private Long basketCampaignId;
    @Column(name = "basket_campaign_discount_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal basketCampaignDiscountAmount = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV toplamı (KDV matrahına dahil,
     * yevmiyede 600 → 360.05 reklasifiye edilir) + konaklama vergisi (%2, KDV matrahına dahil DEĞİL). */
    @Column(name = "special_tax_total", precision = 18, scale = 2, nullable = false)
    private BigDecimal specialTaxTotal = BigDecimal.ZERO;
    /** bkz. PROGRESS madde 135 ([TC-FIYAT-008/009]) - ödeme koşulu (erken ödeme iskontosu / vade farkı). */
    @Column(name = "payment_term_id")
    private Long paymentTermId;
    @Column(name = "accommodation_tax_rate", precision = 5, scale = 2, nullable = false)
    private BigDecimal accommodationTaxRate = BigDecimal.ZERO;
    @Column(name = "accommodation_tax_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal accommodationTaxAmount = BigDecimal.ZERO;
    /** Incoterms teslim şekli (EXW/FOB/CIF...) - ihracat faturası. */
    @Column(name = "delivery_terms", length = 20)
    private String deliveryTerms;
    /** UBL PaymentMeansCode (10=nakit, 42=havale/EFT, 48=kredi kartı, 1=belirtilmemiş). */
    @Column(name = "payment_means_code", length = 10)
    private String paymentMeansCode;
    // e-Arşiv internet satışı (profil EARSIV + internet satışı işaretli iken zorunlu)
    @Column(name = "earsiv_site_url", length = 300)
    private String earsivSiteUrl;
    @Column(name = "earsiv_payment_method", length = 30)
    private String earsivPaymentMethod;
    @Column(name = "earsiv_payment_agent", length = 120)
    private String earsivPaymentAgent;
    @Column(name = "earsiv_payment_date")
    private LocalDate earsivPaymentDate;
    @Column(name = "earsiv_carrier_vkn", length = 11)
    private String earsivCarrierVkn;
    @Column(name = "earsiv_carrier_name", length = 200)
    private String earsivCarrierName;
    @Column(name = "earsiv_shipment_date")
    private LocalDate earsivShipmentDate;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DocumentSource source = DocumentSource.STANDARD;

    /** field_definitions: sales.invoices.form / tasiyici_firma, surucu_adi, arac_plakasi. */
    @Column(name = "carrier_company")
    private String carrierCompany;

    @Column(name = "driver_name")
    private String driverName;

    @Column(name = "vehicle_plate", length = 20)
    private String vehiclePlate;

    /** field_definitions: sales.invoices.form / invoice_profile, invoice_type, waybill_number, order_number, contract_number (bkz. V11). */
    @Column(name = "invoice_profile", length = 30)
    private String invoiceProfile;

    @Column(name = "invoice_type", length = 30)
    private String invoiceType;
/** Fatura Tipi bağlantısı (master_data_items.id, INVOICE_TYPE). `invoiceType` teknik anahtarı olarak KALIR. */
    @Column(name = "invoice_type_id")
    private Long invoiceTypeId;

    @Column(name = "waybill_number", length = 50)
    private String waybillNumber;

    /** bkz. GÖREV bölüm 4 (madde 48) - "[ ] İrsaliye Bilgisi Ekle" toggle'ının açtığı alan. */
    @Column(name = "waybill_date")
    private LocalDate waybillDate;

    @Column(name = "order_number", length = 50)
    private String orderNumber;

    @Column(name = "contract_number", length = 50)
    private String contractNumber;

    /** bkz. PROGRESS.md madde 34 (V15) - musterinin party_addresses'teki BILLING/BOTH adreslerinden secilir. */
    @Column(name = "billing_address_id")
    private Long billingAddressId;

    /** bkz. PROGRESS.md madde 39 (V18) - field_definitions: sales.invoices.form / currency, notes. */
    @Column(length = 3)
    private String currency = "TRY";

    /** Para Birimi bağlantısı (master_data_items.id, CURRENCY). `currency` teknik anahtarı olarak KALIR. */
    @Column(name = "currency_id")
    private Long currencyId;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "efatura_provider", length = 30)
    private String efaturaProvider;

    /** bkz. GÖREV bölüm 7 (madde 46) - {@link EfaturaStatus}. Onceden String idi, hicbir akis
     * kullanmiyordu (tum satirlar 'NONE'); bu gorev gercek bir yasam dongusune baglar. */
    @Enumerated(EnumType.STRING)
    @Column(name = "efatura_status", length = 20)
    private EfaturaStatus efaturaStatus = EfaturaStatus.NONE;

    @Column(name = "efatura_uuid", length = 100)
    private String efaturaUuid;

    /** bkz. PROGRESS madde 153 — GİB Şematron uyumlu kanonik fatura seri no'su (örn.
     * {@code FAT2026000000086}); {@code sendToGib}'de {@code UblXmlBuilder.gibInvoiceSerialId}
     * ile üretilip kalıcı yazılır. Görüntüleme amaçlı (Fatura Listesi "GİB Fatura No" sütunu). */
    @Column(name = "gib_invoice_number", length = 20)
    private String gibInvoiceNumber;

    /** bkz. PROGRESS madde 153 — İADE tipli faturada, iade edilen ORİJİNAL faturanın id'si. GİB
     * Şematron kuralı: İADE faturası {@code <cac:BillingReference>} ile orijinali referanslamalı. */
    @Column(name = "original_invoice_id")
    private Long originalInvoiceId;

    /** bkz. kullanicinin "GİB'e Gönder... gerçek UBL-TR XML... entegratöre POST" talimati (V65) -
     * son gonderim denemesinin HTTP hatasi/istisna metni (basarili gonderimde temizlenir). */
    @Column(name = "efatura_send_error", columnDefinition = "TEXT")
    private String efaturaSendError;

    /** bkz. ayni talimat (V65) - entegratore GERCEKTEN gonderildigi an (basarili/basarisiz
     * fark etmeksizin en son deneme zamani); denetim izi icindir. */
    @Column(name = "efatura_sent_at")
    private LocalDateTime efaturaSentAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    /** bkz. "PERSONEL FORMU VE FATURA YÖNETİMİ HATA DÜZELTME & REFACTORING" master prompt
     * bölüm 3 (V48) - 'ACIK' | 'KAPALI'. Mevcut {@link #status}/{@link #efaturaStatus}
     * (evrak resmi durumu) alanlarından TAMAMEN BAĞIMSIZ, salt {@link
     * com.serp.service.InvoicePaymentStatusService} tarafından yazılan, kullanıcı tarafından
     * DOĞRUDAN değiştirilemeyen (read-only) bir tahsilat statüsüdür. */
    @Column(name = "payment_status", length = 10, nullable = false)
    private String paymentStatus = "ACIK";

    /** bkz. sınıf yorumu (payment_status) - faturanın kalan (henüz tahsil edilmemiş) tutarı;
     * {@link com.serp.service.InvoicePaymentStatusService} tarafından FIFO ile hesaplanıp
     * kalıcı olarak yazılır (her sayfa yüklemesinde yeniden hesaplanmaz). */
    @Column(name = "remaining_balance", precision = 18, scale = 2, nullable = false)
    private BigDecimal remainingBalance = BigDecimal.ZERO;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<InvoiceItem> items = new ArrayList<>();

    /** bkz. PROGRESS madde 114 bölüm 4.3 - GİB onayı (confirmEfatura) sırasında bu olay için
     * tanımlı bir yevmiye kayıt şablonu bulunamazsa, onay AKIŞI ROLLBACK OLMAZ; bunun yerine bu
     * geçici (persist EDİLMEYEN) alan doldurulur ve frontend uyarı toast'unu gösterir. */
    @Transient
    private String journalWarning;
}
