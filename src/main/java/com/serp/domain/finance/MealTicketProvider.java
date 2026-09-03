package com.serp.domain.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008] / [TC-POS-004]) - yemek çeki/kartı firması
 * (Sodexo, Edenred, Multinet, Ticket, Setcard ...). POS'ta YEMEK_CEKI ile tahsil edilen tutarlar
 * bu firmadan alacak (108.02) doğurur; firma dönemsel olarak komisyonunu kesip net hakedişi öder.
 */
@Entity
@Table(name = "meal_ticket_providers")
@Getter
@Setter
@NoArgsConstructor
public class MealTicketProvider {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 30)
    private String code;

    /** Ciro payı komisyon oranı % (firma hakedişten keser). */
    @Column(name = "commission_rate", nullable = false, precision = 6, scale = 3)
    private BigDecimal commissionRate = BigDecimal.ZERO;

    @Column(name = "commission_vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal commissionVatRate = new BigDecimal("20");

    @Column(name = "receivable_account", nullable = false, length = 20)
    private String receivableAccount = "108.02";

    @Column(name = "settlement_bank_account_id")
    private Long settlementBankAccountId;

    @Column(name = "settlement_day")
    private Integer settlementDay;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
