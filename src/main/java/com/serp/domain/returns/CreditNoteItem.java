package com.serp.domain.returns;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "credit_note_items")
@Getter
@Setter
@NoArgsConstructor
public class CreditNoteItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "credit_note_id")
    private CreditNote creditNote;

    @Column(name = "product_id")
    private Long productId;

    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    @Column(name = "unit_price", precision = 18, scale = 2, nullable = false)
    private BigDecimal unitPrice;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate = new BigDecimal("20");

    @Column(name = "line_total", precision = 18, scale = 2)
    private BigDecimal lineTotal;

    /** bkz. PROGRESS madde 185 - kit/BOM kalemi iadesinde bileşen başına lot/seri seçimi (bkz.
     * InvoiceItem'daki aynı alan, madde 184). */
    @Column(name = "component_serial_selections_json", columnDefinition = "TEXT")
    private String componentSerialSelectionsJson;
}
