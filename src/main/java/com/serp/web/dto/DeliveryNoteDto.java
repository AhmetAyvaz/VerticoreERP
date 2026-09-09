package com.serp.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class DeliveryNoteDto {
    private Long id;
    private Long companyId;
    private String direction;
    private String deliveryNoteNumber;
    private String partyType;
    private Long partyId;
    private Long warehouseId;
    private LocalDate deliveryDate;
    private Long shippingAddressId;
    private LocalDateTime actualShipDate;
    private String vehiclePlate;
    private String carrierTaxNumber;
    /** bkz. GÖREV bölüm 3 (madde 48) - Şoför Adı/Soyadı. */
    private String driverName;
    /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
     * Architecture" master prompt bölüm 6.C - Taşıyıcı Firma İsmi + seçilen Şoför kartının id'si. */
    private String carrierTitle;
    private Long driverId;
    /** bkz. PROGRESS madde 135 ([TC-SEVK-001] / [TC-SAT-010]). */
    private String driver2Name;
    private String driver2Tckn;
    private String trailerPlate;
    private Integer packageCount;
    private String packageType;
    private String transportMode;
    private java.time.LocalDateTime departureTime;
    private String receiverName;
    private String receiverTckn;
    private Boolean isConsignment;
    private String status;
    /** bkz. "e-İRSALİYE KESİN STATE MACHINE VE DURUM BAZLI İŞ AKIŞI REFACTORING" master prompt
     * bölüm 2 - TEK ve MERKEZİ state machine alanı (TASLAK/ONAY_BEKLIYOR/GONDERIME_HAZIR/
     * YOLDA_ALICI_ONAYI_BEKLENIYOR/KABUL_EDILDI/KISMI_KABUL/REDDEDILDI); eski AYRI
     * `approvalStatus`+`edespatchStatus`(+`gibErrorMessage`) alanlarının YERİNE geçer. */
    private String state;
    private String approvalRejectionReason;
    /** bkz. GÖREV bölüm 3 "REDDEDILDI (Yeni İrsaliye Oluştur)" - kopya irsaliyede orijinaline
     * işaret eder (yalnızca kopyalarda dolu). */
    private Long originalDeliveryNoteId;
    private String source;
    /** bkz. master prompt bölüm 4.5 (V42) - resmi GİB e-İrsaliye şablonunun ETTN'i. */
    private String ettn;
    /** bkz. PROGRESS madde 153 — GİB Belge No (e_document_integration_details'ten; Uyumsoft
     * e-İrsaliye entegrasyonu tamamlanınca otomatik dolar). Liste "GİB Belge No" sütunu. */
    private String gibDocumentNumber;
    private List<DeliveryNoteItemDto> items = new ArrayList<>();
    /** bkz. PROGRESS madde 124 bölüm 1 - İrsaliye formundaki çoklu-sipariş seçim dropdown'ından
     * gelen kaynak sipariş id'leri (yalnızca istek; kalıcı değil). create() bunlar için
     * sales_order_delivery_notes join satırlarını kurar (belge zinciri). */
    private List<Long> sourceOrderIds;

    /** bkz. GÖREV bölüm 3 - salt-okunur, sunucu tarafında çözülen görüntüleme alanları. */
    private String warehouseName;
    private String shippingAddressText;
    /** bkz. GÖREV bölüm 3 ("Bağlı Fatura Bağlantısı") - FATURALASTIRILDI durumundaysa dolar. */
    private Long linkedInvoiceId;
    private String linkedInvoiceNumber;

    /** bkz. kullanıcının "gerçek UBL-TR XML... entegratöre POST" talimatı (V65) - InvoiceDto ile
     * AYNI ilke: son gönderim denemesinin hata metni/zamanı. {@code integratorSentAt} dolu ama
     * state hâlâ GONDERIME_HAZIR ise "gönderildi, alıcı sonucu bekleniyor" anlamına gelir (bkz.
     * DeliveryNoteListPage.tsx). */
    private String gibErrorMessage;
    private java.time.LocalDateTime integratorSentAt;
    /** bkz. PROGRESS madde 118 - liste "BAĞLI BELGELER" rozeti (doğrudan bağlı belgeler). */
    private java.util.List<RelatedDocumentDto> relatedDocuments = new java.util.ArrayList<>();

    // bkz. PROGRESS madde 155 FAZ 1/6 - FATURA DURUMU süreç izleme kolonu
    private java.math.BigDecimal invoiceableQuantityTotal;
    private java.math.BigDecimal invoicedQuantityTotal;
}
