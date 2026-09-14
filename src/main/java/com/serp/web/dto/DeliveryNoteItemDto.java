package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class DeliveryNoteItemDto {
    /** bkz. GÖREV bölüm 12/13 (madde 63) - Kısmi Kabul yanıtı gönderiminde ("respond") satırı
     * tanımlamak için gerekli; önceden bu DTO'da yoktu (satırlar yalnızca dizideki sırayla
     * eşleniyordu). */
    private Long id;
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private String notes;
    /** bkz. GÖREV bölüm 4 (madde 46) - bkz. InvoiceItemDto.unitMultiplier ile AYNI. */
    private BigDecimal unitMultiplier;
    /** bkz. PROGRESS madde 133 FAZ B - seçilen alternatif birim kodu. */
    private String unitCode;
    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - fiili toplam ağırlık. */
    private java.math.BigDecimal catchWeight;
    private Boolean isSecondaryUnit;
    /** bkz. PROGRESS madde 133 FAZ B ([TC-DEPO-001] carryover) - lot/seri/SKT. */
    private String lotNo;
    private String serialNo;
    private java.time.LocalDate expiryDate;
    /** bkz. PROGRESS madde 184 - kit/BOM kalemi için bileşen başına lot/seri seçimi (bkz.
     * InvoiceItemDto'daki aynı alan). */
    private java.util.List<ComponentSerialSelectionDto> componentSerialSelections;
    /** bkz. PROGRESS madde 184 - kit-dışı SERIAL takipli kalemde miktar>1 için seri no listesi. */
    private java.util.List<String> serialNumbers;

    /** bkz. GÖREV bölüm 3 (madde 48) - satır tablosundaki ham `productId` gösterimi kaldırıldı;
     * salt-okunur, sunucu tarafında (N+1-önleyici toplu sorgu ile) çözülür. */
    private String stockCode;
    private String productName;
    private String unit;

    /** bkz. GÖREV bölüm 12/13 - Kısmi Kabul/Red yanıtı sonrası dolan alanlar. */
    private BigDecimal acceptedQuantity;
    private BigDecimal rejectedQuantity;
    private String rejectionReason;
    // bkz. PROGRESS madde 155 FAZ 1 - irsaliye→fatura kalem izleme + Short-Close
    private BigDecimal invoicedQuantity;
    private BigDecimal invoiceableQuantity;
    private BigDecimal remainingInvoiceQuantity;
    private Boolean invoiceShortClosed;
    private Long sourceOrderItemId;
    /** bkz. PROGRESS madde 162 FAZ 3 - kaynak siparişin numarası, salt-okunur, sunucu tarafında
     * (toplu sorguyla) çözülür - "Bağlı Belgeler" rozet barının etiketi (bkz. OfferOrderMapper
     * #setSourceDocLabel ile AYNI ilke). */
    private String sourceDocLabel;
    // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY)
    private java.math.BigDecimal discount1;
    private java.math.BigDecimal discount2;
    private java.math.BigDecimal discount3;
    private java.math.BigDecimal vatRate;
    private String priceSource;
    private String lineNote;
}
