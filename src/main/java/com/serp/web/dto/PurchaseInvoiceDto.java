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
public class PurchaseInvoiceDto {
    private Long id;
    private Long companyId;
    private String invoiceNumber;
    private Long supplierId;
    private Long warehouseId;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    private String status;
    /** bkz. GÖREV bölüm 7 (madde 46) - {@link com.serp.domain.common.EfaturaStatus}. */
    private String efaturaStatus;
    /** bkz. GÖREV bölüm 11 (madde 63) - "Reddet" gerekçesi. */
    private String approvalRejectionReason;
    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    /** bkz. PROGRESS madde 132 FAZ A - sorumlu sıfatıyla tevkif edilen toplam KDV. */
    private BigDecimal withholdingTaxTotal;
    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - alış tarafı ÖTV toplamı (maliyete dahil). */
    private BigDecimal specialTaxTotal;
    private String invoiceProfile;
    private String invoiceType;
    /** Fatura Tipi id bağlantısı (master_data_items.id). */
    private Long invoiceTypeId;
    private String waybillNumber;
    /** bkz. GÖREV bölüm 4 (madde 48) - "İrsaliye Bilgisi Ekle" toggle'ının İrsaliye Tarihi alanı. */
    private LocalDate waybillDate;
    private String orderNumber;
    private String contractNumber;
    private String currency;
    /** Para Birimi id bağlantısı (master_data_items.id). İstekte gönderilirse `currency` bundan türetilir. */
    private Long currencyId;
    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm D - fatura tarihindeki kur
     * snapshot'ı (currency TRY ise null); yalnızca gösterim/raporlar için, salt-okunur. */
    private BigDecimal exchangeRate;
    private String notes;
    /** bkz. GÖREV bölüm 3/4 (madde 48) - InvoiceDto.sourceDeliveryNoteIds ile AYNI (yalnızca istek). */
    private List<Long> sourceDeliveryNoteIds;
    /** bkz. PROGRESS madde 161 FAZ 2 - InvoiceDto.sourceOrderIds ile AYNI (yalnızca istek) —
     * "Belge Çağır" ile irsaliyesiz doğrudan sipariş(ler)den çağrılan kalemlerin sipariş id'leri. */
    private List<Long> sourceOrderIds;
    private List<PurchaseInvoiceItemDto> items = new ArrayList<>();

    /** bkz. GÖREV bölüm 3 (V48) - salt-okunur; bkz. PurchaseInvoice.paymentStatus/remainingBalance. */
    private String paymentStatus;
    private BigDecimal remainingBalance;

    /** bkz. PROGRESS madde 114 bölüm 4.3 - bkz. InvoiceDto.journalWarning. */
    private String journalWarning;

    /** bkz. GÖREV bölüm 4 (madde 48) - salt-okunur, sunucu tarafında çözülen görüntüleme alanları.
     * `gibEttn`: PurchaseInvoice entity'sinde henüz karşılığı yok (gelen e-Fatura GİB entegrasyonu/
     * ingestion akışı bu görevin kapsamı dışında) - şimdilik daima null döner, ileride eklenecek
     * gelen e-Fatura entegrasyonu için alan burada rezerve edilmiştir. */
    private String gibEttn;
    /** bkz. PROGRESS madde 153 — GİB Şematron uyumlu kanonik fatura seri no'su (satış tarafıyla SİMETRİK). */
    private String gibInvoiceNumber;
    /** bkz. PROGRESS madde 153 — İADE tipli alış faturasında iade edilen orijinal faturanın id'si. */
    private Long originalInvoiceId;
    /** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
     * EKRANLARI REFACTORING" master prompt bölüm 1 "Statü Güncellemesi" - salt-okunur, türetilmiş
     * 'NONE' | 'PARTIAL' | 'FULL' etiketi (yalnızca ONAYLANMIŞ iadeler sayılır). */
    private String returnStatus;
    private String supplierTaxNumber;
    private String supplierTaxOffice;
    private Long linkedDeliveryNoteId;
    private String linkedDeliveryNoteNumber;
    /** bkz. InvoiceDto.linkedDeliveryNoteIds ile AYNI amaç ("ERP Frontend UI/UX
     * İyileştirmeleri" master prompt bölüm 3.D) - TÜM bağlı İrsaliye id'leri. */
    private List<Long> linkedDeliveryNoteIds;
    /** bkz. InvoiceDto.linkedDeliveryNoteNumbers ile AYNI (master prompt bölüm 4.1/4.3). */
    private List<String> linkedDeliveryNoteNumbers;

    /** bkz. InvoiceDto.efaturaSendError/efaturaSentAt ile AYNI (V65). */
    private String efaturaSendError;
    private java.time.LocalDateTime efaturaSentAt;

    /** bkz. InvoiceDto.gibStatusMessage ile AYNI (PROGRESS madde 163). */
    private String gibStatusMessage;

    /** bkz. InvoiceDto.eInvoiceState/isLocked ile AYNI (E-Dönüşüm master promptu bölüm 3) -
     * @JsonProperty gerekçesi için InvoiceDto.java yorumuna bkz. */
    @JsonProperty("eInvoiceState")
    private String eInvoiceState;
    private Boolean isLocked;
    /** bkz. PROGRESS madde 118 - liste "BAĞLI BELGELER" rozeti (doğrudan bağlı belgeler). */
    private java.util.List<RelatedDocumentDto> relatedDocuments = new java.util.ArrayList<>();
}
