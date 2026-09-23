package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 135 ([TC-SAT-010]) - konsinye stok bakiyesi.
 * <ul>
 *   <li><b>OUT</b>: bizim malımız müşteride (mülkiyet bizde); müşteri sattıkça düşülür → toplu fatura.</li>
 *   <li><b>IN</b>: tedarikçinin malı bizde; biz sattıkça düşülür → tedarikçi bize faturalar.</li>
 * </ul>
 */
@Entity
@Table(name = "consignment_balances")
@Getter
@Setter
@NoArgsConstructor
public class ConsignmentBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** OUT | IN */
    @Column(nullable = false, length = 10)
    private String direction;

    @Column(name = "party_type", nullable = false, length = 10)
    private String partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "qty_on_hand", nullable = false, precision = 18, scale = 3)
    private BigDecimal qtyOnHand = BigDecimal.ZERO;

    /** bkz. test.md STK-05 - bakiyenin nazım hesaptaki (maliyet) değeri; kapatmada miktar oranında düşer. */
    @Column(name = "memo_value", nullable = false, precision = 18, scale = 2)
    private BigDecimal memoValue = BigDecimal.ZERO;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
