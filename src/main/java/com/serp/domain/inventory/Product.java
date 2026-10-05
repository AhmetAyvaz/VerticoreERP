package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "products")
@Getter
@Setter
@NoArgsConstructor
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "stock_code", nullable = false, length = 50)
    private String stockCode;

    @Column(name = "product_name", nullable = false)
    private String productName;

    /** TICARI_MAL, HAMMADDE, YARI_MAMUL, MAMUL, HIZMET */
    @Column(name = "product_type", length = 30)
    private String productType;

    @Column(length = 20)
    private String unit;

    /** bkz. GÖREV bölüm 3 - eski serbest-metin `category_code` (V19) yerini alir; {@link Category}'ye FK (bkz. V21 migration). */
    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "max_stock_level", precision = 18, scale = 3)
    private BigDecimal maxStockLevel;

    @Column(name = "default_warehouse_id")
    private Long defaultWarehouseId;

    @Column(name = "currency", length = 10)
    private String currency = "TRY";

    /** Para Birimi bağlantısı (master_data_items.id, CURRENCY). `currency` teknik anahtarı olarak KALIR. */
    @Column(name = "currency_id")
    private Long currencyId;

    /** Ana birim bağlantısı (units.id); `unit` metin kolonu bu birimin teknik anahtarıyla (units.code) eşlenik tutulur. */
    @Column(name = "unit_id")
    private Long unitId;

    @Column(name = "secondary_unit_id")
    private Long secondaryUnitId;

    @Column(name = "secondary_unit", length = 20)
    private String secondaryUnit;

    @Column(name = "secondary_unit_multiplier", precision = 18, scale = 6)
    private BigDecimal secondaryUnitMultiplier;

    @Column(name = "purchase_price", precision = 18, scale = 2)
    private BigDecimal purchasePrice = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - hareketli ağırlıklı ortalama maliyet
     * (her mal girişinde yeniden hesaplanır); {@code lastCost} son giriş birim maliyeti.
     * FIFO yönteminde çıkış maliyeti {@code stock_cost_layers}'tan gelir. */
    @Column(name = "moving_avg_cost", precision = 18, scale = 4, nullable = false)
    private BigDecimal movingAvgCost = BigDecimal.ZERO;
    @Column(name = "last_cost", precision = 18, scale = 4, nullable = false)
    private BigDecimal lastCost = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı ürün (et/peynir/hurda):
     * satırda hem adet ({@code quantity}) hem fiili ağırlık ({@code catchWeight}) girilir; stok
     * ve fiyat FİİLİ AĞIRLIKTAN hesaplanır. {@code nominalWeight} ± {@code weightTolerancePct}
     * dışındaki tartım uyarı verir. */
    @Column(name = "is_catch_weight", nullable = false)
    private Boolean isCatchWeight = false;
    @Column(name = "nominal_weight", precision = 18, scale = 3)
    private BigDecimal nominalWeight;
    @Column(name = "weight_tolerance_pct", precision = 5, scale = 2, nullable = false)
    private BigDecimal weightTolerancePct = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV/ÖİV'ye tabi ürün. {@code specialTaxRate}
     * nispi (%), {@code specialTaxFixedAmount} maktu (ana birim başına); ikisi de kullanılabilir.
     * ÖTV, KDV matrahına DAHİL edilir. */
    @Column(name = "is_special_tax_liable", nullable = false)
    private Boolean isSpecialTaxLiable = false;
    @Column(name = "special_tax_code", length = 20)
    private String specialTaxCode;
    @Column(name = "special_tax_rate", precision = 9, scale = 4, nullable = false)
    private BigDecimal specialTaxRate = BigDecimal.ZERO;
    @Column(name = "special_tax_fixed_amount", precision = 18, scale = 4, nullable = false)
    private BigDecimal specialTaxFixedAmount = BigDecimal.ZERO;

    @Column(name = "sales_price", precision = 18, scale = 2)
    private BigDecimal salesPrice = BigDecimal.ZERO;

    @Column(name = "purchase_vat_rate", precision = 5, scale = 2)
    private BigDecimal purchaseVatRate;

    /** bkz. V231 - master_data_items(VAT_RATE).id, YALNIZCA izleme/raporlama amaçlı (bkz.
     * InvoiceItem#vatRateId yorumu - AYNI ilke: hesaplama HER ZAMAN {@link #purchaseVatRate}
     * sayısal alanından, bu id yalnızca "hangi katalog satırı seçilmişti" izler). */
    @Column(name = "purchase_vat_rate_id")
    private Long purchaseVatRateId;

    @Column(name = "sales_vat_rate", precision = 5, scale = 2)
    private BigDecimal salesVatRate;

    /** bkz. #purchaseVatRateId yorumu - AYNI ilke, {@link #salesVatRate} için. */
    @Column(name = "sales_vat_rate_id")
    private Long salesVatRateId;

    /** bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI, ÜRÜN İSKONTO OTO-DOLDURMA..."
     * master prompt bölüm 2 (V43) - Fatura kalem satırına ürün seçilince otomatik aktarılan
     * varsayılan iskonto oranı (%). */
    @Column(name = "default_discount_rate", precision = 5, scale = 2)
    private BigDecimal defaultDiscountRate = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - ürün seçilince fatura kalemine otomatik
     * dolacak varsayılan GİB tevkifat kodu; null → tevkifata tabi değil. */
    @Column(name = "withholding_code", length = 10)
    private String withholdingCode;

    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-107]) - GTİP + menşe (ihracat kalemlerine otomatik). */
    @Column(name = "gtip_code", length = 20)
    private String gtipCode;

    @Column(name = "origin_country", length = 3)
    private String originCountry;

    /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - NONE | SERIAL | LOT | LOT_EXPIRY. Ölü
     * {@code INV_TRACK_SERIAL_LOT_NUMBER} parametresi canlandırıldı: master anahtar açıksa bu
     * alan seçilebilir; LOT_EXPIRY ürünlerde giriş SKT ister, çıkış FEFO uygular. */
    @Column(name = "tracking_type", nullable = false, length = 15)
    private String trackingType = "NONE";

    // bkz. PROGRESS madde 126 - Pricing & Contract Engine (spec §6 Validation Engine, §4.4 Kit Pricing).
    /** Minimum satış birim fiyatı - altına düşen fiyat Validation Engine'e takılır (parametrik aksiyon). */
    @Column(name = "minimum_sale_price", precision = 18, scale = 4)
    private BigDecimal minimumSalePrice;

    /** Minimum alış birim fiyatı. */
    @Column(name = "minimum_purchase_price", precision = 18, scale = 4)
    private BigDecimal minimumPurchasePrice;

    /** Minimum kâr marjı yüzdesi - (satış - maliyet) / maliyet altına düşerse Validation Engine devreye girer. */
    @Column(name = "minimum_margin_percent", precision = 9, scale = 4)
    private BigDecimal minimumMarginPercent;

    /** Set/Paket ürün fiyatlandırma stratejisi (HEADER_LEVEL | COMPONENT_LEVEL). */
    @Column(name = "kit_pricing_strategy", length = 20)
    private String kitPricingStrategy = "HEADER_LEVEL";

    @Column(name = "critical_stock_level", precision = 18, scale = 3)
    private BigDecimal criticalStockLevel = BigDecimal.ZERO;

    @Column(name = "current_stock", precision = 18, scale = 3)
    private BigDecimal currentStock = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 116 bölüm 6/7 - Onaylanmış Satış Siparişleri nedeniyle başka
     * satışlarda kullanılması engellenen (taahhüt edilen) miktar. Kullanılabilir stok =
     * {@code currentStock - qtyReserved}. İŞ KURALIYLA negatif olamaz ({@code
     * StockReservationService} guard'ı). Satış Siparişi APPROVED → artar; iptal → kalan
     * (sevk edilmemiş) kısım çözülür; İrsaliye onayı → hem currentStock hem qtyReserved düşer. */
    @Column(name = "qty_reserved", precision = 18, scale = 3, nullable = false)
    private BigDecimal qtyReserved = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 116 bölüm 6/17 - Onaylanmış Satın Alma Siparişleri nedeniyle
     * gelmesi beklenen miktar. Satın Alma Siparişi APPROVED → artar; iptal → kalan çözülür;
     * mal kabul → currentStock artar, qtyOnWay düşer. İŞ KURALIYLA negatif olamaz. */
    @Column(name = "qty_on_way", precision = 18, scale = 3, nullable = false)
    private BigDecimal qtyOnWay = BigDecimal.ZERO;

    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 12 - Reddedilen/Kısmi Kabul'de eksik çıkan e-İrsaliye miktarları
     * SATILABİLİR {@link #currentStock}a değil buraya yazılır (bilinçli kapsam sınırı: bu
     * projede henüz depo-bazlı gerçek stok yok - bkz. PROGRESS.md Faz 2 - literal "Karantina
     * Deposu" yerine bu şirket-geneli sayaç kullanılır). */
    @Column(name = "quarantine_stock", precision = 18, scale = 3)
    private BigDecimal quarantineStock = BigDecimal.ZERO;

    /** field_definitions: inventory.products.form / raf_lokasyon_kodu. */
    @Column(name = "shelf_location_code", length = 50)
    private String shelfLocationCode;

    /** bkz. PROGRESS madde 135 ([TC-BIRIM-006 / TC-DEPO-016]) - lojistik / ölçü. */
    @Column(name = "gross_weight_kg", precision = 18, scale = 3)
    private BigDecimal grossWeightKg;
    @Column(name = "net_weight_kg", precision = 18, scale = 3)
    private BigDecimal netWeightKg;
    @Column(name = "width_cm", precision = 12, scale = 2)
    private BigDecimal widthCm;
    @Column(name = "height_cm", precision = 12, scale = 2)
    private BigDecimal heightCm;
    @Column(name = "depth_cm", precision = 12, scale = 2)
    private BigDecimal depthCm;
    @Column(name = "volume_m3", precision = 18, scale = 4)
    private BigDecimal volumeM3;
    /** bkz. PROGRESS madde 135 ([TC-DEPO-013] / [TC-SAT-051]) - tedarik süresi / MOQ / tercihli tedarikçi. */
    @Column(name = "lead_time_days")
    private Integer leadTimeDays;
    @Column(name = "min_order_qty", precision = 18, scale = 3)
    private BigDecimal minOrderQty;
    @Column(name = "preferred_supplier_id")
    private Long preferredSupplierId;
    /** bkz. PROGRESS madde 135 ([TC-SAT-010]) - konsinye takipli ürün. */
    @Column(name = "is_consignment_tracked", nullable = false)
    private Boolean isConsignmentTracked = false;
    /** bkz. PROGRESS madde 135 ([TC-DEPO-011]) - set/paket ürün (BOM); satışta bileşenler stoktan düşer. */
    @Column(name = "is_kit", nullable = false)
    private Boolean isKit = false;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    /** bkz. Faz S / S1a - aynı gruptaki stok kartları vitrinde tek ürün sayfasında toplanır (boş = grupsuz). */
    @Column(name = "variant_group", length = 100)
    private String variantGroup;

    /** bkz. Faz S / S6a - kargo ücreti hesabında kullanılan desi (hacimsel ağırlık); boş = 0 sayılır. */
    @Column(name = "desi", precision = 10, scale = 2)
    private BigDecimal desi;
}
