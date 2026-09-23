package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "invoice_items")
@Getter
@Setter
@NoArgsConstructor
public class InvoiceItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id")
    private Invoice invoice;

    @Column(name = "product_id")
    private Long productId;

    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    @Column(name = "unit_price", precision = 18, scale = 2, nullable = false)
    private BigDecimal unitPrice;

    /** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
     * EKRANLARI REFACTORING" master prompt bölüm 2 - satış ANINDAKİ ürün maliyetinin (Product.
     * purchasePrice) snapshot'ı (unitPrice/vatRate ile AYNI "satır snapshot" ilkesi). Satış
     * iadesi STMM ters kaydı ve stok giriş maliyeti için kullanılır - satış fiyatıyla
     * KARIŞTIRILMAZ. Bu alan eklenmeden ÖNCE oluşturulmuş satırlarda NULL kalır. */
    @Column(name = "unit_cost", precision = 18, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "discount_1", precision = 5, scale = 2)
    private BigDecimal discount1 = BigDecimal.ZERO;

    @Column(name = "discount_2", precision = 5, scale = 2)
    private BigDecimal discount2 = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 135 ([TC-FIYAT-001]) - 3+ kademeli bileşik iskonto (%10+5+2+1). */
    @Column(name = "discount_3", precision = 5, scale = 2)
    private BigDecimal discount3 = BigDecimal.ZERO;
    @Column(name = "discount_4", precision = 5, scale = 2)
    private BigDecimal discount4 = BigDecimal.ZERO;

    /** bkz. PROGRESS.md madde 39 (V18) - discount1/discount2 (yuzde) ile AYNI satirda birlikte
     * kullanilmaz; frontend '%' modundaysa discount1/discount2, 'TL' modundaysa bu alani doldurur. */
    @Column(name = "discount_amount", precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate = new BigDecimal("20");

    /** bkz. V231 - master_data_items(VAT_RATE).id, YALNIZCA izleme/raporlama amaçlı (kullanıcı
     * kararı: KDV hesaplaması HER ZAMAN {@link #vatRate} sayısal alanından yapılır, bu id ASLA
     * hesaplamanın kaynağı değildir - katalogda oran değişse bile geçmiş satırlar etkilenmez). */
    @Column(name = "vat_rate_id")
    private Long vatRateId;

    /** @deprecated bkz. PROGRESS madde 132 - {@link #withholdingCode} + kesir kullanılır; oran alanı
     * geriye uyum için korunur (eski kayıtlar). */
    @Deprecated
    @Column(name = "withholding_rate", precision = 5, scale = 2)
    private BigDecimal withholdingRate = BigDecimal.ZERO;

    // ── bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - KDV kısmi tevkifatı ──
    /** GİB tevkifat kodu ("601"..."627"); null → tevkifat yok. */
    @Column(name = "withholding_code", length = 10)
    private String withholdingCode;

    /** Tevkifat kesri payı snapshot'ı (ör. 7 → 7/10). */
    @Column(name = "withholding_numerator")
    private Integer withholdingNumerator;

    /** Tevkifat kesri paydası snapshot'ı (ör. 10). */
    @Column(name = "withholding_denominator")
    private Integer withholdingDenominator;

    /** Bu kalemde tevkif edilen KDV tutarı (hesaplanan KDV × kesir). */
    @Column(name = "withholding_tax_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal withholdingTaxAmount = BigDecimal.ZERO;

    // ── bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-046 / TC-VERGI-107]) - istisna / GTİP / menşe ──
    /** GİB istisna gerekçe kodu (301 ihracat, 351 diplomatik ...); null → KDV'li normal kalem. */
    @Column(name = "tax_exemption_reason_code", length = 10)
    private String taxExemptionReasonCode;

    /** GTİP (Gümrük Tarife İstatistik Pozisyonu) - ihracat/ithalat kalemleri için. */
    @Column(name = "gtip_code", length = 20)
    private String gtipCode;

    /** Menşe ülke (ISO-3166 alpha-2, ör. "TR", "DE"). */
    @Column(name = "origin_country", length = 3)
    private String originCountry;

    /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - lot/seri takipli üründe çıkışta seçilen
     * parti (boşsa FEFO); SKT bilgi amaçlı gösterilir/UBL'e taşınır. */
    @Column(name = "lot_no", length = 60)
    private String lotNo;
    @Column(name = "serial_no", length = 80)
    private String serialNo;
    @Column(name = "expiry_date")
    private java.time.LocalDate expiryDate;

    /** bkz. PROGRESS madde 184 - kit/BOM kalemi için bileşen başına lot/seri seçimi, JSON
     * ({@code List<ComponentSerialSelectionDto>}) olarak saklanır (params_json/progress_json
     * kalıbı - bkz. EdefterJob). approve() anında {@link com.serp.service.KitComponentService}
     * tarafından çözülür. */
    @Column(name = "component_serial_selections_json", columnDefinition = "TEXT")
    private String componentSerialSelectionsJson;

    /** bkz. PROGRESS madde 184 - kit-dışı (plain) SERIAL takipli kalemde miktar>1 iken seçilen
     * seri no listesi, virgülle ayrılmış. Boşsa ve miktar==1 ise tekil {@link #serialNo} kullanılır. */
    @Column(name = "serial_numbers", columnDefinition = "TEXT")
    private String serialNumbers;

    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - bu kaleme isabet eden ÖTV (KDV matrahına dahil). */
    @Column(name = "special_tax_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal specialTaxAmount = BigDecimal.ZERO;

    /** bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - bu tutarın HANGİ {@link
     * com.serp.domain.accounting.SpecialTaxDefinition}'dan geldiği (ürünün kayıt anındaki {@code
     * specialTaxCode}'u, denormalize) - tanım-bazlı hesap kırılımı (bkz. SpecialTaxAccountRouter)
     * için gerekli, {@code specialTaxAmount} tek başına bunu taşımıyordu. */
    @Column(name = "special_tax_code", length = 30)
    private String specialTaxCode;

    @Column(name = "line_total", precision = 18, scale = 2)
    private BigDecimal lineTotal;

    /** bkz. GÖREV bölüm 4 (madde 46) - satır oluşturulduğu ANDAKİ İkincil Birim çarpanının
     * snapshot'ı (Product.secondaryUnitMultiplier sonradan değişse dahi bu satır etkilenmez -
     * unitPrice/vatRate ile AYNI ilke). Ana Birim seçiliyken her zaman 1. */
    @Column(name = "unit_multiplier", precision = 18, scale = 4)
    private BigDecimal unitMultiplier = BigDecimal.ONE;

    /** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - seçilen alternatif birim kodu (görünüm); miktar matematiği unitMultiplier snapshot'ı üzerinden. */
    @Column(name = "unit_code", length = 20)
    private String unitCode;

    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartili üründe fiili toplam ağırlik (stok + fiyat bundan). */
    @Column(name = "catch_weight", precision = 18, scale = 3)
    private java.math.BigDecimal catchWeight;

    /** bkz. GÖREV bölüm 4 - yalnızca GÖRÜNÜM içindir (hangi birimin seçildiğini hatırlar);
     * gerçek hesap/stok dönüşümü DAİMA {@link #unitMultiplier} ile yapılır. */
    @Column(name = "is_secondary_unit")
    private Boolean isSecondaryUnit = false;

    /** bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
     * prompt bölüm 4.2 - "Kalem / Satır Bazlı Kaynak İrsaliye İzlenebilirliği". Çoklu irsaliye
     * birleştirilip faturaya dönüştürüldüğünde bu satırın HANGİ irsaliyeden geldiğini işaretler
     * (bkz. DeliveryNoteToInvoiceService) - denormalizasyonu önlemek için yalnızca FK, irsaliye
     * numarası TEKRAR saklanmaz. Manuel oluşturulan faturalarda (irsaliyeden gelmeyen) null kalır. */
    @Column(name = "source_despatch_id")
    private Long sourceDespatchId;

    /** bkz. PROGRESS madde 116 bölüm 21 - {@link #sourceDespatchId} ile AYNI ilke: Satış
     * Siparişinden faturaya dönüşen satırın hangi {@code sales_order_items.id}'den geldiğini
     * işaretler (denormalizasyon yok, yalnızca FK); manuel/irsaliyeden gelen satırlarda null. */
    @Column(name = "source_order_item_id")
    private Long sourceOrderItemId;

    /** bkz. PROGRESS madde 155 FAZ 1 - "Belge Çağır" ile hangi irsaliye kaleminden aktarıldığı
     * (SourceNoteLineId). Fatura onayında irsaliye kaleminin {@code invoiced_quantity}'si bu FK
     * ile geri güncellenir. */
    @Column(name = "source_delivery_note_item_id")
    private Long sourceDeliveryNoteItemId;

    /** bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - satır bazlı not/açıklama; dönüşümde taşınır. */
    @Column(name = "line_note", length = 500)
    private String lineNote;

    // ── bkz. PROGRESS madde 126 FAZ 5 - Pricing Engine snapshot alanları (spec §5) ──
    @Column(name = "base_unit_price", precision = 18, scale = 4)
    private BigDecimal baseUnitPrice;

    @Column(name = "net_unit_price", precision = 18, scale = 4)
    private BigDecimal netUnitPrice;

    @Column(name = "pricing_currency", length = 3)
    private String pricingCurrency;

    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    /** COMMERCIAL_AGREEMENT | PRICE_LIST | PRODUCT_CARD | MANUAL_OVERRIDE */
    @Column(name = "price_source_type", length = 30)
    private String priceSourceType;

    @Column(name = "price_source_id")
    private Long priceSourceId;

    @Column(name = "price_rule_id")
    private Long priceRuleId;

    @Column(name = "agreement_id")
    private Long agreementId;

    @Column(name = "agreement_version")
    private Integer agreementVersion;

    @Column(name = "is_price_overridden", nullable = false)
    private Boolean isPriceOverridden = false;

    @Column(name = "override_reason", length = 1000)
    private String overrideReason;

    @Column(name = "override_user_id")
    private Long overrideUserId;

    /** Ham JSON (spec §5 pricing_snapshot). */
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "pricing_snapshot")
    private String pricingSnapshot;

    // ── bkz. PROGRESS madde 143 - Kampanya alanları (additive - "manual_discount_applied" YAZILMAZ,
    // yukarıdaki isPriceOverridden AYNEN kullanılır) ──
    @Column(name = "applied_campaign_id")
    private Long appliedCampaignId;

    @Column(name = "is_promotional_gift", nullable = false)
    private Boolean isPromotionalGift = false;

    /** bkz. PROGRESS madde 173 - "Konsinye Sat" akışı: bu kalem, müşteride konsinye olarak bekleyen
     * (daha önce {@code StockVoucherService} CONSIGNMENT/OUT ile fiilen sevk edilmiş) malı
     * kapatıyor - onayda depo stoğuna DOKUNULMAZ, yalnızca {@code ConsignmentBalance} düşer. */
    @Column(name = "is_consignment_settlement", nullable = false)
    private Boolean isConsignmentSettlement = false;

    /** bkz. test.md STK-05 - bu kalemin konsinye nazım hesaptan kapattığı değer (iptalde birebir geri açılır). */
    @Column(name = "consignment_memo_value", precision = 18, scale = 2)
    private java.math.BigDecimal consignmentMemoValue;
}
