package com.serp.domain.purchase;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "purchase_invoice_items")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseInvoiceItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_invoice_id")
    private PurchaseInvoice purchaseInvoice;

    @Column(name = "product_id")
    private Long productId;

    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    @Column(name = "unit_price", precision = 18, scale = 2, nullable = false)
    private BigDecimal unitPrice;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate = new BigDecimal("20");

    /** bkz. V231 - master_data_items(VAT_RATE).id, YALNIZCA izleme/raporlama amaçlı (kullanıcı
     * kararı: KDV hesaplaması HER ZAMAN {@link #vatRate} sayısal alanından yapılır, bu id ASLA
     * hesaplamanın kaynağı değildir - katalogda oran değişse bile geçmiş satırlar etkilenmez). */
    @Column(name = "vat_rate_id")
    private Long vatRateId;

    // ── bkz. test.md ALS-01 (madde 242 FAZ 4) - PurchaseOrderItem (discountRate/discount2/
    // discount3/discountAmount) ile SİMETRİK 3 kademeli + sabit tutar iskonto (V215). ──
    @Column(name = "discount_1", precision = 5, scale = 2)
    private BigDecimal discount1 = BigDecimal.ZERO;
    @Column(name = "discount_2", precision = 5, scale = 2)
    private BigDecimal discount2 = BigDecimal.ZERO;
    @Column(name = "discount_3", precision = 5, scale = 2)
    private BigDecimal discount3 = BigDecimal.ZERO;
    @Column(name = "discount_amount", precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    // ── bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - KDV tevkifatı (sorumlu sıfatıyla) ──
    @Column(name = "withholding_code", length = 10)
    private String withholdingCode;
    @Column(name = "withholding_numerator")
    private Integer withholdingNumerator;
    @Column(name = "withholding_denominator")
    private Integer withholdingDenominator;
    @Column(name = "withholding_tax_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal withholdingTaxAmount = BigDecimal.ZERO;

    // ── bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - mal kabulünde lot/seri/SKT girişi ──
    @Column(name = "lot_no", length = 60)
    private String lotNo;
    @Column(name = "serial_no", length = 80)
    private String serialNo;
    @Column(name = "production_date")
    private java.time.LocalDate productionDate;
    @Column(name = "expiry_date")
    private java.time.LocalDate expiryDate;
    @Column(name = "supplier_batch_ref", length = 120)
    private String supplierBatchRef;

    @Column(name = "line_total", precision = 18, scale = 2)
    private BigDecimal lineTotal;

    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - alış tarafında ÖTV (maliyete dahil / 153). */
    @Column(name = "special_tax_amount", precision = 18, scale = 2, nullable = false)
    private java.math.BigDecimal specialTaxAmount = BigDecimal.ZERO;

    /** bkz. GÖREV bölüm 4 (madde 46) - bkz. InvoiceItem.unitMultiplier ile AYNI ilke. */
    @Column(name = "unit_multiplier", precision = 18, scale = 4)
    private BigDecimal unitMultiplier = BigDecimal.ONE;

    /** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - seçilen alternatif birim kodu (görünüm); miktar matematiği unitMultiplier snapshot'ı üzerinden. */
    @Column(name = "unit_code", length = 20)
    private String unitCode;

    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartili üründe fiili toplam ağırlik (stok + fiyat bundan). */
    @Column(name = "catch_weight", precision = 18, scale = 3)
    private java.math.BigDecimal catchWeight;

    @Column(name = "is_secondary_unit")
    private Boolean isSecondaryUnit = false;

    /** bkz. InvoiceItem.sourceDespatchId ile AYNI ilke (master prompt bölüm 4.2) - alım
     * tarafının çoklu irsaliye birleştirme karşılığı. */
    @Column(name = "source_despatch_id")
    private Long sourceDespatchId;

    /** bkz. PROGRESS madde 116 bölüm 21 - Satın Alma Siparişinden faturaya dönüşen satırın
     * kaynak {@code purchase_order_items.id}'si (bkz. InvoiceItem.sourceOrderItemId ile AYNI). */
    @Column(name = "source_order_item_id")
    private Long sourceOrderItemId;

    /** bkz. PROGRESS madde 161 FAZ 1 - {@code InvoiceItem.sourceDeliveryNoteItemId} (madde 155
     * FAZ 1) ile SİMETRİK: kısmi irsaliye→fatura (Belge Çağır) dönüşümünde kaynak irsaliye
     * kaleminin {@code delivery_note_items.id}'si (kalem-seviyesi kalan miktar izleme). */
    @Column(name = "source_delivery_note_item_id")
    private Long sourceDeliveryNoteItemId;

    /** bkz. PROGRESS madde 161 FAZ 3 - Belge Çağır ile kaynak sipariş hedef faturadan FARKLI para
     * biriminde ise doldurulur: {@code unitPrice} hedef para birimine ÇEVRİLMİŞ tutar, bu ikisi
     * kaynağın ORİJİNAL para birimi/tutarıdır (denetim izi). İkisi de null ise dönüşüm
     * uygulanmamıştır (aynı para birimi). */
    @Column(name = "original_currency", length = 3)
    private String originalCurrency;

    @Column(name = "original_unit_price", precision = 18, scale = 4)
    private java.math.BigDecimal originalUnitPrice;

    /** bkz. PROGRESS madde 194 - "Konsinye Al": bu kalem, tedarikçide daha önce CONSIGNMENT/IN
     * Stok Fişi ile fiilen depoya ALINMIŞ malın mülkiyet devrini (fatura) temsil eder - depo
     * stoğu zaten oradaydı, bu faturanın onayı/GİB'i {@code ConsignmentBalance}'ı kapatıyor -
     * onayda depo stoğuna DOKUNULMAZ, yalnızca {@code ConsignmentBalance} düşer (madde 173'teki
     * InvoiceItem.isConsignmentSettlement ile AYNI mimari, PURCHASE/IN yönünde simetriği). */
    @Column(name = "is_consignment_settlement", nullable = false)
    private Boolean isConsignmentSettlement = false;

    /** bkz. test.md STK-05 - bu kalemin konsinye nazım hesaptan kapattığı değer (iptalde birebir geri açılır). */
    @Column(name = "consignment_memo_value", precision = 18, scale = 2)
    private java.math.BigDecimal consignmentMemoValue;
}
