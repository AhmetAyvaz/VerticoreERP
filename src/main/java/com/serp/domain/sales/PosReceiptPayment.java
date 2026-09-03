package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 133 FAZ B ([TC-POS-003 / TC-POS-004]) - bir POS kasa fişinin tek bir
 * ödeme bileşeni (parçalı ödeme: Nakit + Kart + Yemek Çeki + Açık Hesap ...). */
@Entity
@Table(name = "pos_receipt_payments")
@Getter
@Setter
@NoArgsConstructor
public class PosReceiptPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "receipt_id", nullable = false)
    private Long receiptId;

    /** NAKIT | KREDI_KARTI | ACIK_HESAP | YEMEK_CEKI | HEDIYE_CEKI | HAVALE */
    @Column(nullable = false, length = 20)
    private String method;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "account_id")
    private Long accountId;

    @Column(length = 120)
    private String reference;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - YEMEK_CEKI bileşenlerinde hangi yemek çeki
     * firmasına ait olduğu (Sodexo/Edenred/Multinet...). Mutabakat/hakediş bu alanla toplanır. */
    @Column(name = "meal_ticket_provider_id")
    private Long mealTicketProviderId;

    /** Mutabakat fişi kesildiğinde ilgili {@code meal_ticket_settlements.id} - tekrar mutabakata girmez. */
    @Column(name = "settlement_id")
    private Long settlementId;
}
