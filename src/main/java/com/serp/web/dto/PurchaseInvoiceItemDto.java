package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PurchaseInvoiceItemDto {
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal vatRate;
    /** bkz. V231 - master_data_items(VAT_RATE).id, id KULLANICI UI'INDA GOSTERILMEZ (izleme amaçlı). */
    private Long vatRateId;
    /** bkz. test.md ALS-01 (madde 242 FAZ 4) - InvoiceItemDto (Satış) ile SİMETRİK 3 kademeli
     * + sabit tutar iskonto (PurchaseOrderItem ile aynı şekil). */
    private BigDecimal discount1;
    private BigDecimal discount2;
    private BigDecimal discount3;
    private BigDecimal discountAmount;
    /** bkz. PROGRESS madde 132 FAZ A - KDV tevkifatı (sorumlu sıfatıyla). */
    private String withholdingCode;
    private Integer withholdingNumerator;
    private Integer withholdingDenominator;
    private BigDecimal withholdingTaxAmount;
    /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - mal kabulde lot/seri/SKT girişi. */
    private String lotNo;
    private String serialNo;
    private java.time.LocalDate productionDate;
    private java.time.LocalDate expiryDate;
    private String supplierBatchRef;
    private BigDecimal lineTotal;
    /** bkz. GÖREV bölüm 4 (madde 46) - bkz. InvoiceItemDto.unitMultiplier ile AYNI. */
    private BigDecimal unitMultiplier;
    /** bkz. PROGRESS madde 133 FAZ B - seçilen alternatif birim kodu. */
    private String unitCode;
    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - fiili toplam ağırlık. */
    private java.math.BigDecimal catchWeight;
    private Boolean isSecondaryUnit;

    /** bkz. GÖREV bölüm 4 (madde 48) - InvoiceItemDto ile AYNI. */
    private String stockCode;
    private String productName;
    private String unit;
    private BigDecimal vatAmount;

    /** bkz. InvoiceItemDto.sourceDespatchId/Number ile AYNI (master prompt bölüm 4.2/4.3). */
    private Long sourceDespatchId;
    private String sourceDespatchNumber;
    /** bkz. PROGRESS madde 161 FAZ 2 - InvoiceItemDto.sourceOrderItemId/sourceDeliveryNoteItemId
     * ile SİMETRİK (satın alma "Belge Çağır" paritesi) - hangi sipariş/irsaliye kaleminden
     * geldiği (kalan-miktar izleme için). */
    private Long sourceOrderItemId;
    private Long sourceDeliveryNoteItemId;
    /** bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barının etiketi: kaynak sipariş/
     * irsaliye numarası, hangi FK doluysa ondan salt-okunur çözülür (sourceDespatchNumber ile
     * aynı değeri taşıyabilir - amaç tek, tip-bağımsız bir gruplama anahtarı sağlamak). */
    private String sourceDocLabel;
    /** bkz. PROGRESS madde 161 FAZ 3 - kur dönüşümü denetim izi (bkz. PurchaseInvoiceItem
     * javadoc'u ile AYNI). */
    private String originalCurrency;
    private BigDecimal originalUnitPrice;

    /** bkz. PROGRESS madde 194 - "Konsinye Al": InvoiceItemDto.isConsignmentSettlement ile AYNI
     * (madde 173), PURCHASE/IN yönünde simetriği. */
    private Boolean isConsignmentSettlement;
}
