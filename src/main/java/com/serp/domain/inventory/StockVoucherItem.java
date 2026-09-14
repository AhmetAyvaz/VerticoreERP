package com.serp.domain.inventory;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 137 - stok fişi kalemi. */
@Entity
@Table(name = "stock_voucher_items")
@Getter
@Setter
@NoArgsConstructor
public class StockVoucherItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "voucher_id", nullable = false)
    @JsonIgnore
    private StockVoucher voucher;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    /** APPROVE anında güncel WACC birim maliyeti mühürlenir. */
    @Column(name = "unit_cost", nullable = false, precision = 18, scale = 2)
    private BigDecimal unitCost = BigDecimal.ZERO;

    /** SCRAP 30/c için ürünün varsayılan alış KDV oranı. */
    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal vatRate = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 138 - LOCATION_TRANSFER: kaynak adresli-depo lokasyonu. */
    @Column(name = "source_location_id")
    private Long sourceLocationId;

    /** bkz. PROGRESS madde 138 - LOCATION_TRANSFER: hedef adresli-depo lokasyonu. */
    @Column(name = "target_location_id")
    private Long targetLocationId;

    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    /** bkz. PROGRESS madde 184 - kit/BOM kalemi için bileşen başına lot/seri seçimi, JSON olarak
     * saklanır (bkz. InvoiceItem'daki aynı alan). StockVoucher'da kit-dışı SERIAL desteklenmediği
     * için (madde 176) bunun eşleniği yok - yalnızca kit-bileşen SERIAL'i içindir. */
    @Column(name = "component_serial_selections_json", columnDefinition = "TEXT")
    private String componentSerialSelectionsJson;

    /** bkz. PROGRESS madde 184 - StockVoucherItem DTO katmanı olmadan doğrudan JSON istek
     * gövdesinden deserialize edildiği için (bkz. StockVoucherController.VoucherRequest), bu alan
     * Jackson'ın isteği doğrudan entity'ye yazdığı köprü - persist EDİLMEZ, yalnız {@code
     * StockVoucherService#attachItems}'da JSON'a serialize edilip yukarıdaki kalıcı kolona yazılır. */
    @Transient
    private java.util.List<com.serp.web.dto.ComponentSerialSelectionDto> componentSerialSelections;

    @Column(name = "line_note", length = 300)
    private String lineNote;
}
