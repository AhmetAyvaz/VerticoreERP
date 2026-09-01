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

    /** bkz. PROGRESS.md madde 39 (V18) - discount1/discount2 (yuzde) ile AYNI satirda birlikte
     * kullanilmaz; frontend '%' modundaysa discount1/discount2, 'TL' modundaysa bu alani doldurur. */
    @Column(name = "discount_amount", precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate = new BigDecimal("20");

    @Column(name = "withholding_rate", precision = 5, scale = 2)
    private BigDecimal withholdingRate = BigDecimal.ZERO;

    @Column(name = "line_total", precision = 18, scale = 2)
    private BigDecimal lineTotal;

    /** bkz. GÖREV bölüm 4 (madde 46) - satır oluşturulduğu ANDAKİ İkincil Birim çarpanının
     * snapshot'ı (Product.secondaryUnitMultiplier sonradan değişse dahi bu satır etkilenmez -
     * unitPrice/vatRate ile AYNI ilke). Ana Birim seçiliyken her zaman 1. */
    @Column(name = "unit_multiplier", precision = 18, scale = 4)
    private BigDecimal unitMultiplier = BigDecimal.ONE;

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
}
