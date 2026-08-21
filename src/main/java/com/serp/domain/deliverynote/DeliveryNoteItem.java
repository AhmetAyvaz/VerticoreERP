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

    @Column(name = "is_secondary_unit")
    private Boolean isSecondaryUnit = false;
}
