package com.serp.domain.deliverynote;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "delivery_note_items")
@Getter
@Setter
@NoArgsConstructor
public class DeliveryNoteItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_note_id")
    private DeliveryNote deliveryNote;

    @Column(name = "product_id")
    private Long productId;

    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    @Column(name = "unit_price", precision = 18, scale = 2)
    private BigDecimal unitPrice;

    /** bkz. PROGRESS.md madde 39 (V18) - field_definitions: sales/purchases.delivery_notes.form / item_notes. */
    @Column(length = 255)
    private String notes;

    /** bkz. GÖREV bölüm 4 (madde 46) - bkz. InvoiceItem.unitMultiplier ile AYNI ilke; irsaliyede
     * fiyat hesabı yoktur, yalnızca stok hareketinin Ana Birim'e çevrilmesinde kullanılır. */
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

    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 12/13 - Kısmi Kabul yanıtında alıcının GERÇEKTEN teslim aldığını kabul
     * ettiği miktar (Ana Birim); Tam Kabul'de {@code quantity}yle eşittir, doldurulması
     * ŞART DEĞİLDİR (yalnızca PARTIALLY_ACCEPTED/REJECTED yanıtında anlamlıdır). */
    @Column(name = "accepted_quantity", precision = 18, scale = 3)
    private BigDecimal acceptedQuantity;

    /** bkz. sınıf yorumu - reddedilen/eksik/hasarlı net miktar (Ana Birim); "Hatalı/Eksik
     * Listesi" Drawer'ında (bkz. bölüm 13) satır satır gösterilir. */
    @Column(name = "rejected_quantity", precision = 18, scale = 3)
    private BigDecimal rejectedQuantity;

    @Column(name = "rejection_reason", length = 255)
    private String rejectionReason;

    /** bkz. PROGRESS madde 116 bölüm 10/21 - Sipariş (Satış/Satın Alma) → İrsaliye dönüşümünde
     * bu satırın hangi {@code sales_order_items.id} / {@code purchase_order_items.id}'den
     * geldiğini işaretler; irsaliye onayında sipariş satırının {@code dispatched_quantity} /
     * {@code received_quantity}'si bu FK ile geri güncellenir. Manuel irsaliyede null. */
    @Column(name = "source_order_item_id")
    private Long sourceOrderItemId;

    /** bkz. PROGRESS madde 155 FAZ 1 - bu irsaliye kaleminden faturalanan toplam miktar
     * (İrsaliye → Fatura "Belge Çağır" akışında kalem-seviyesi izleme). */
    @Column(name = "invoiced_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal invoicedQuantity = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 155 FAZ 1 - kalanı faturalanmayacak: kalem kısa-kapatıldı. */
    @Column(name = "invoice_short_closed", nullable = false)
    private boolean invoiceShortClosed = false;

    // ── bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - iskonto/KDV/fiyat kaynağı dönüşümde taşınır
    // (İrsaliye UI'da gizli olabilir ama veri korunur → Sipariş→İrsaliye→Fatura zincirinde kayıp yok).
    @Column(name = "discount1", precision = 5, scale = 2)
    private BigDecimal discount1 = BigDecimal.ZERO;
    @Column(name = "discount2", precision = 5, scale = 2)
    private BigDecimal discount2 = BigDecimal.ZERO;
    @Column(name = "discount3", precision = 5, scale = 2)
    private BigDecimal discount3 = BigDecimal.ZERO;
    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate;
    @Column(name = "price_source", length = 30)
    private String priceSource;

    // ── bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - lot/seri/SKT ──
    @Column(name = "lot_no", length = 60)
    private String lotNo;
    @Column(name = "serial_no", length = 80)
    private String serialNo;
    @Column(name = "expiry_date")
    private java.time.LocalDate expiryDate;

    /** bkz. PROGRESS madde 184 - kit/BOM kalemi için bileşen başına lot/seri seçimi, JSON olarak
     * saklanır (bkz. InvoiceItem'daki aynı alan). */
    @Column(name = "component_serial_selections_json", columnDefinition = "TEXT")
    private String componentSerialSelectionsJson;

    /** bkz. PROGRESS madde 184 - kit-dışı SERIAL takipli kalemde miktar>1 için seçilen seri no
     * listesi, virgülle ayrılmış. */
    @Column(name = "serial_numbers", columnDefinition = "TEXT")
    private String serialNumbers;

    /** Faturalanabilir taban miktar: kabul edilen (varsa) yoksa irsaliye miktarı. */
    @Transient
    public BigDecimal getInvoiceableQuantity() {
        BigDecimal base = acceptedQuantity != null ? acceptedQuantity : quantity;
        return base == null ? BigDecimal.ZERO : base;
    }

    /** Kalan faturalanabilir miktar; kısa-kapatıldıysa 0. */
    @Transient
    public BigDecimal getRemainingInvoiceQuantity() {
        if (invoiceShortClosed) {
            return BigDecimal.ZERO;
        }
        BigDecimal inv = invoicedQuantity == null ? BigDecimal.ZERO : invoicedQuantity;
        BigDecimal r = getInvoiceableQuantity().subtract(inv);
        return r.signum() < 0 ? BigDecimal.ZERO : r;
    }
}
