package com.serp.web.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ProductDto {
    private Long id;
    private Long companyId;
    private String stockCode;
    private String productName;
    private String productType;
    private String unit;
    /** Ana birim (units.id). İstekte gönderilirse `unit` bundan türetilir. */
    private Long unitId;
    /** Salt-okunur: ana birimin adı/sembolü. */
    private String unitName;
    private String unitSymbol;
    private BigDecimal purchasePrice;
    private BigDecimal salesPrice;
    private BigDecimal purchaseVatRate;
    /** bkz. V231 - master_data_items(VAT_RATE).id, id KULLANICI UI'INDA GOSTERILMEZ (izleme amaçlı). */
    private Long purchaseVatRateId;
    private BigDecimal salesVatRate;
    /** bkz. V231 - #purchaseVatRateId ile AYNI ilke. */
    private Long salesVatRateId;
    /** bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI, ÜRÜN İSKONTO OTO-DOLDURMA..."
     * master prompt bölüm 2 (V43). */
    private BigDecimal defaultDiscountRate;
    private BigDecimal criticalStockLevel;
    /** Salt-okunur (liste): ürünün yayında olduğu vitrin adları (virgülle); yoksa boş. Bkz. PROGRESS Faz T / T10. */
    private String storefrontNames;
    private BigDecimal currentStock;
    /** bkz. PROGRESS madde 116 bölüm 6/33 - salt-okunur; onaylı satış siparişlerince taahhüt edilen. */
    private BigDecimal qtyReserved;
    /** bkz. PROGRESS madde 116 bölüm 6/33 - salt-okunur; onaylı satın alma siparişlerince beklenen tedarik. */
    private BigDecimal qtyOnWay;
    /** bkz. test.md MINOR (KAT-STOK-02/13) - hesaplanmış, salt-okunur alanlar: kullanılabilir stok
     * ({@code currentStock - qtyReserved}) ve güncel hareketli ortalama maliyet - ürün kartında
     * gösterilebilsin diye DTO'ya eklendi. */
    private BigDecimal availableStock;
    private BigDecimal movingAvgCost;
    private String shelfLocationCode;
    private Boolean isActive;
    /** bkz. GÖREV bölüm 2-3 (madde 45) - eski tekil `barcode` yerine Sistem+Harici barkodların dinamik dizisi. */
    private List<ProductBarcodeDto> barcodes;
    /** Salt-okunur (yalnızca liste ekranında, N+1-önleyici olarak doldurulur): birincil barkod. */
    private String primaryBarcode;
    /** bkz. UI/UX Yeniden Tasarım Paketi madde 11 - salt-okunur (N+1-önleyici): ana ürün resmi (data URI). */
    private String primaryImageDataUri;
    /** bkz. GÖREV bölüm 3 - eski `categoryCode` (serbest metin) yerine gerçek {@link com.serp.domain.inventory.Category} FK'i. */
    private Long categoryId;
    /** Salt-okunur (yalnizca yanitta doldurulur): kategorinin ID tabanli tam yolunun insan-okur karsiligi, orn. "Gida > Mantar Ürünleri". */
    private String categoryPathLabel;
    private BigDecimal maxStockLevel;
    private Long defaultWarehouseId;
    private String currency;
    /** Para Birimi id bağlantısı (master_data_items.id). İstekte gönderilirse `currency` bundan türetilir. */
    private Long currencyId;
    private String secondaryUnit;
    /** Ürün kartı "Muhasebe Hesap Bağlantısı" (Stok Hesap Bağlantısı vitrini): 153 / 600 / 621 hesap kodları.
     * İstekte null = değiştirme, boş = bağlantıyı kaldır; yanıtta mevcut ürüne-özel bağlantılar döner. */
    private String stockAccountCode;
    private String salesAccountCode;
    private String cogsAccountCode;
    private Long secondaryUnitId;
    private String secondaryUnitName;
    private String secondaryUnitSymbol;
    private BigDecimal secondaryUnitMultiplier;
    /** bkz. PROGRESS madde 131 (test.md GAP-01 / LOGIC-02) - Fiyat Validasyon Motoru (spek §6)
     * girdileri: bu 3 alan DB/entity'de vardı ama DTO+form'da yoktu → hiçbir yerden girilemiyordu. */
    private BigDecimal minimumSalePrice;
    private BigDecimal minimumPurchasePrice;
    private BigDecimal minimumMarginPercent;
    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - varsayılan GİB tevkifat kodu. */
    private String withholdingCode;
    private String gtipCode;
    private String originCountry;
    /** bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - NONE | SERIAL | LOT | LOT_EXPIRY. */
    private String trackingType;
    /** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - çok seviyeli birim tanımları
     * (ana birim dahil). Boş gelirse mevcut birimler korunur. */
    private List<ProductUnitDto> units;
    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı ürün. */
    private Boolean isCatchWeight;
    private BigDecimal nominalWeight;
    private BigDecimal weightTolerancePct;
    /** bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV/ÖİV'ye tabi ürün. */
    private Boolean isSpecialTaxLiable;
    private String specialTaxCode;
    private BigDecimal specialTaxRate;
    private BigDecimal specialTaxFixedAmount;
    /** bkz. PROGRESS madde 135 ([TC-BIRIM-006]) - lojistik / ölçü. */
    private BigDecimal grossWeightKg;
    private BigDecimal netWeightKg;
    private BigDecimal widthCm;
    private BigDecimal heightCm;
    private BigDecimal depthCm;
    private BigDecimal volumeM3;
    /** bkz. PROGRESS madde 135 ([TC-DEPO-013] / [TC-SAT-051]). */
    private Integer leadTimeDays;
    private BigDecimal minOrderQty;
    private Long preferredSupplierId;
    private Boolean isConsignmentTracked;
    /** bkz. PROGRESS madde 135 ([TC-DEPO-011]) - set/paket ürün. */
    private Boolean isKit;
}
