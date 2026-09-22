package com.serp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class InvoiceDto {
    private Long id;
    private Long companyId;
    private String invoiceNumber;
    private Long customerId;
    private Long warehouseId;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    private String paymentType;
    private String status;
    /** bkz. GÖREV bölüm 7 (madde 46) - {@link com.serp.domain.common.EfaturaStatus}. */
    private String efaturaStatus;
    /** bkz. GÖREV bölüm 11 (madde 63) - "Reddet" gerekçesi. */
    private String approvalRejectionReason;
    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    /** bkz. PROGRESS madde 132 FAZ A - toplam tevkif KDV (salt-okunur, sunucu hesaplar). */
    private BigDecimal withholdingTaxTotal;
    /** Salt-okunur: alıcının/satıcının el değiştiren tutarı = grandTotal − withholdingTaxTotal. */
    private BigDecimal payableTotal;
    // bkz. PROGRESS madde 132 FAZ A - istisna / döviz / dip iskonto / e-Arşiv internet satış
    private String taxExemptionReasonCode;
    private String taxExemptionReason;
    private BigDecimal exchangeRate;
    private BigDecimal headerDiscountAmount;
    /** bkz. PROGRESS madde 143 FAZ 3 - eşiği geçince otomatik uygulanan sepet kampanyası (salt-okunur,
     * sunucu hesaplar); özet kartında "Sepet Kampanya İndirimi" satırı. */
    private Long basketCampaignId;
    private BigDecimal basketCampaignDiscountAmount;
    /** bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV toplamı (salt-okunur, sunucu) +
     * konaklama vergisi (oran girdi; tutar salt-okunur). */
    private BigDecimal specialTaxTotal;
    /** İstemci girdi: konaklama vergisini uygula (oran parametreden) - `accommodationTaxRate` verilmişse o kullanılır. */
    private Boolean applyAccommodationTax;
    private BigDecimal accommodationTaxRate;
    private BigDecimal accommodationTaxAmount;
    private String deliveryTerms;
    private String paymentMeansCode;
    private String earsivSiteUrl;
    private String earsivPaymentMethod;
    private String earsivPaymentAgent;
    private java.time.LocalDate earsivPaymentDate;
    private String earsivCarrierVkn;
    private String earsivCarrierName;
    private java.time.LocalDate earsivShipmentDate;
    private String source;
    private String carrierCompany;
    private String driverName;
    private String vehiclePlate;
    private String invoiceProfile;
    private String invoiceType;
    /** Fatura Tipi id bağlantısı (master_data_items.id). */
    private Long invoiceTypeId;
    private String waybillNumber;
    /** bkz. GÖREV bölüm 4 (madde 48) - "İrsaliye Bilgisi Ekle" toggle'ının İrsaliye Tarihi alanı. */
    private LocalDate waybillDate;
    private String orderNumber;
    private String contractNumber;
    private Long billingAddressId;
    private String currency;
    /** Para Birimi id bağlantısı (master_data_items.id). İstekte gönderilirse `currency` bundan türetilir. */
    private Long currencyId;
    private String notes;
    /** Yalnizca istek (request) alani - kalici degil. bkz. SalesInvoiceController "Nihai Tuketici". */
    private Boolean retailCustomer;
    /** bkz. GÖREV bölüm 3/4 (madde 48) - "📄 Faturalaştır" client-side pre-fill akışı: yalnızca
     * istek (request) alanı, kalıcı değil. Doluysa, create() bu id'lerdeki İrsaliyeleri OPEN'dan
     * INVOICED'a çevirir ve invoice_delivery_notes bağlantısını kurar (aynı stok-tekrar-etmeme
     * garantisi için - bkz. SalesInvoiceService.approve()'daki `fromDeliveryNote` kontrolü). */
    private List<Long> sourceDeliveryNoteIds;
    /** bkz. PROGRESS madde 124 bölüm 1 - Fatura formundaki çoklu-sipariş seçim dropdown'ından gelen
     * kaynak sipariş id'leri (yalnızca istek; kalıcı değil). create() bunlar için sales_order_invoices
     * join satırlarını kurar - belge zinciri (madde 118/123). */
    private List<Long> sourceOrderIds;
    private List<InvoiceItemDto> items = new ArrayList<>();

    /** bkz. GÖREV bölüm 3 (V48) - salt-okunur; bkz. Invoice.paymentStatus/remainingBalance. */
    private String paymentStatus;
    private BigDecimal remainingBalance;

    /** bkz. GÖREV bölüm 4 (madde 48) - salt-okunur, sunucu tarafında çözülen görüntüleme alanları
     * (e-Fatura detay ekranı için GİB ETTN/VKN-TCKN/Vergi Dairesi/açık adres ve İrsaliye geri-linki). */
    private String gibEttn;
    /** bkz. PROGRESS madde 153 — GİB Şematron uyumlu kanonik fatura seri no'su (örn.
     * {@code FAT2026000000086}); gönderim anında yazılır, Fatura Listesi "GİB Fatura No" sütunu. */
    private String gibInvoiceNumber;
    /** bkz. PROGRESS madde 153 — İADE tipli faturada iade edilen orijinal faturanın id'si
     * (GİB {@code cac:BillingReference} için ZORUNLU). */
    private Long originalInvoiceId;
    /** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
     * EKRANLARI REFACTORING" master prompt bölüm 1 "Statü Güncellemesi" - salt-okunur, türetilmiş
     * 'NONE' | 'PARTIAL' | 'FULL' etiketi (yalnızca ONAYLANMIŞ iadeler sayılır). */
    private String returnStatus;
    private String customerTaxNumber;
    private String customerTaxOffice;
    private String billingAddressText;
    private Long linkedDeliveryNoteId;
    private String linkedDeliveryNoteNumber;
    /** bkz. "ERP Frontend UI/UX İyileştirmeleri" master prompt (bölüm 3.D) - Yevmiye Fişi
     * Detayı QuickDetailDrawer'ının İrsaliye Nested Akordiyonu için: `linkedDeliveryNoteId`
     * (tekil, `findFirst()` ile çözülür) TEK bir İrsaliye gösterirdi - oysa `invoice_delivery_
     * notes` GERÇEKTEN çoktan-çoğa (bir fatura BİRDEN FAZLA İrsaliye'den "Faturalaştır" ile
     * oluşabilir, bkz. DeliveryNoteToInvoiceService). Bu alan TÜM bağlı İrsaliye id'lerini
     * taşır - eski tekil alanlar GERİYE DÖNÜK UYUMLULUK için DOKUNULMADI. */
    private List<Long> linkedDeliveryNoteIds;
    /** bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
     * prompt bölüm 4.1/4.3 - {@link #linkedDeliveryNoteNumber} (tekil, `findFirst()`) ile AYNI
     * eksik: Fatura Listesi'ndeki "BAĞLI İRSALİYE" sütunu ve Fatura Detayı'ndaki "Bağlı
     * İrsaliyeler" paneli TÜM bağlı irsaliye numaralarını (küçük rozetler halinde) göstermesi
     * gerekirken yalnızca İLKİNİ görüyordu - bu alan `linkedDeliveryNoteIds`nin İNSAN-OKUR
     * (numara) karşılığıdır, aynı sırada.
     */
    private List<String> linkedDeliveryNoteNumbers;

    /** bkz. kullanıcının "gerçek UBL-TR XML... entegratöre POST" talimatı (V65) - son gönderim
     * denemesinin hata metni (basarili gonderimde null) ve zamani; entegrator adresi
     * yapılandırılmamışsa/erişilemezse kullanıcının "GİB'e Gönder" tekrar deneyebilmesi için. */
    private String efaturaSendError;

    /** bkz. PROGRESS madde 163 - GİB REDDETTİ ile hâlâ kuyrukta/işleniyor durumunun karışmaması
     * için Uyumsoft'tan gelen HAM durum metninin ("Kuyrukta", "GİB'e İletildi" vb.) Türkçe
     * karşılığı; yalnızca bilgilendirme, `efaturaStatus`/`eInvoiceState` DEĞİŞMEZ. Yalnızca
     * PENDING (Cevap Bekleniyor) iken doludur. */
    private String gibStatusMessage;

    /** bkz. PROGRESS madde 114 bölüm 4.3 - GİB onayında bu olay için tanımlı bir yevmiye kayıt
     * şablonu bulunamadığında frontend'in toast göstermesi için (yalnızca confirm-efatura yanıtında). */
    private String journalWarning;
    private java.time.LocalDateTime efaturaSentAt;

    /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - {@link
     * com.serp.domain.common.EInvoiceStateResolver}'dan türetilen, salt-okunur, 7 değerli TEK
     * durum: TASLAK/KAYDEDILDI/ONAYLANDI/CEVAP_BEKLENIYOR/GIB_ONAYLANDI/GIB_REDDEDILDI/
     * IPTAL_EDILDI. Frontend buton haritası artık bu alanı okur (eski `status`/`efaturaStatus`
     * ikilisine dağıtılmış ad-hoc mantık YERİNE). */
    // bkz. bulunan gercek hata - Lombok'un "eInvoiceState" alani icin urettigi getter
    // (getEInvoiceState) Jackson tarafindan "einvoiceState" (BASINDAKI IKI BUYUK HARF birlikte
    // kucultuluyor) olarak serilestiriliyordu - frontend'in bekledigi "eInvoiceState" ile
    // ESLESMIYORDU. @JsonProperty ile JSON anahtari ACIKCA sabitlendi.
    @JsonProperty("eInvoiceState")
    private String eInvoiceState;
    private Boolean isLocked;
    /** bkz. PROGRESS madde 118 - liste "BAĞLI BELGELER" rozeti (doğrudan bağlı belgeler). */
    private java.util.List<RelatedDocumentDto> relatedDocuments = new java.util.ArrayList<>();
}
