package com.serp.domain.accounting;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "posting_rule_lines")
@Getter
@Setter
@NoArgsConstructor
public class PostingRuleLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "posting_rule_id")
    private PostingRule postingRule;

    /** Sabit TDHP kodu (Orn: 120.01) ya da {DEFAULT_CASH_ACCOUNT} / {DEFAULT_PAYMENT_ACCOUNT} token'i. */
    @Column(name = "account_code", nullable = false, length = 50)
    private String accountCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PostingSide side;

    /** bkz. PROGRESS madde 114 bölüm 4 - V70 ile 20 -> 30 (COMMISSION_VAT_AMOUNT 21 karakter). */
    @Enumerated(EnumType.STRING)
    @Column(name = "amount_basis", nullable = false, length = 30)
    private AmountBasis amountBasis;

    @Column(name = "line_order")
    private Integer lineOrder = 0;
}
