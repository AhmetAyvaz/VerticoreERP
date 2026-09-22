package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class InvoiceItemDto {
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    /** bkz. "İADE FATURALARI STOK HAREKETLERİ..." master prompt bölüm 2 - satış ANINDAKİ
     * ürün maliyeti snapshot'ı (salt-okunur, satır oluşturulurken sunucu tarafında yazılır). */
    private BigDecimal unitCost;
    private BigDecimal discount1;
    private BigDecimal discount2;
    /** bkz. PROGRESS madde 135 ([TC-FIYAT-001]) - 3+ kademeli bileşik iskonto. */
    private BigDecimal discount3;
    private BigDecimal discount4;
    private BigDecimal discountAmount;
    private BigDecimal vatRate;
    /** bkz. V231 - master_data_items(VAT_RATE).id, id KULLANICI UI'INDA GOSTERILMEZ (izleme amaçlı). */
    private Long vatRateId;
    @Deprecated
    private BigDecimal withholdingRate;
    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - GİB tevkifat kodu; null → tevkifat yok. */
    private String withholdingCode;
    /** Salt-okunur (sunucu doldurur): kesir + hesaplanan tevkif KDV. */
    private Integer withholdingNumerator;
    private Integer withholdingDenominator;
    private BigDecimal withholdingTaxAmount;
    /** bkz. PROGRESS madde 132 FAZ A - istisna / GTİP / menşe. */
    private String taxExemptionReasonCode;
    private String gtipCode;
    private String originCountry;
    /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - çıkışta seçilen lot/seri (boşsa FEFO);
     * SKT sunucu tarafında doldurulur (salt-okunur). */
    private String lotNo;
    private String serialNo;
    private java.time.LocalDate expiryDate;
    /** bkz. PROGRESS madde 184 - kit/BOM kalemi (isKit=true) için bileşen başına lot/seri seçimi.
     * LOT/LOT_EXPIRY bileşende opsiyonel (boşsa FEFO); SERIAL bileşende serialNumbers ZORUNLU. */
    private java.util.List<ComponentSerialSelectionDto> componentSerialSelections;
    /** bkz. PROGRESS madde 184 - kit-dışı (plain) SERIAL takipli kalemde miktar>1 iken seçilen
     * seri no listesi; boşsa ve miktar==1 ise tekil {@code serialNo} kullanılır. */
    private java.util.List<String> serialNumbers;
    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - kaleme isabet eden ÖTV (salt-okunur, sunucu). */
    private BigDecimal specialTaxAmount;
    private BigDecimal lineTotal;
    /** bkz. GÖREV bölüm 4 (madde 46) - Ikincil Birim secilince gonderilen carpan (Ana Birim'de 1). */
    private BigDecimal unitMultiplier;
    /** bkz. PROGRESS madde 133 FAZ B - seçilen alternatif birim kodu. */
    private String unitCode;
    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - fiili toplam ağırlık. */
    private java.math.BigDecimal catchWeight;
    private Boolean isSecondaryUnit;

    /** bkz. GÖREV bölüm 4 (madde 48) - DeliveryNoteItemDto ile AYNI; salt-okunur, ham `productId`
     * gösterimi yerine sunucu tarafında (N+1-önleyici toplu sorgu ile) çözülür. */
    private String stockCode;
    private String productName;
    private String unit;
    private BigDecimal vatAmount;

    /** bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
     * prompt bölüm 4.2/4.3 - "GELDİĞİ İRSALİYE" sütunu: bu satırın çoklu irsaliye
     * birleştirmesinde hangi kaynak irsaliyeden geldiği (bkz. InvoiceItem.sourceDespatchId).
     * `sourceDespatchNumber` salt-okunur, sunucu tarafında çözülür (Product alanlarıyla AYNI
     * ilke). Manuel oluşturulan (irsaliyesiz) faturalarda ikisi de null. */
    private Long sourceDespatchId;
    /** bkz. PROGRESS madde 116/155 - kaynak sipariş/irsaliye KALEMİ (kilitli fiyat işareti). */
    private Long sourceOrderItemId;
    private Long sourceDeliveryNoteItemId;
    /** bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - satır bazlı not. */
    private String lineNote;
    private String sourceDespatchNumber;
    /** bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barının etiketi: kaynak sipariş/
     * irsaliye numarası, hangi FK doluysa ondan salt-okunur çözülür. */
    private String sourceDocLabel;

    // bkz. PROGRESS madde 126 FAZ 5 - Pricing Engine snapshot alanları (spec §5).
    private BigDecimal baseUnitPrice;
    private BigDecimal netUnitPrice;
    private String pricingCurrency;
    private BigDecimal exchangeRate;
    private String priceSourceType;
    private Long priceSourceId;
    private Long priceRuleId;
    private Long agreementId;
    private Integer agreementVersion;
    private Boolean isPriceOverridden;
    private String overrideReason;
    private Long overrideUserId;
    /** Ham JSON snapshot (frontend calculate sonucundan aktarır). */
    private String pricingSnapshot;
    // bkz. PROGRESS madde 143 - Kampanya alanları (additive).
    private Long appliedCampaignId;
    private Boolean isPromotionalGift;
    /** bkz. PROGRESS madde 173 - "Konsinye Sat" akışı: bu kalem müşteride bekleyen konsinye
     * malı kapatıyor - onayda depo stoğuna dokunulmaz. */
    private Boolean isConsignmentSettlement;
}
