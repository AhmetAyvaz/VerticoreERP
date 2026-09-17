package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PayrollItemDefinition sınıf yorumu - bir {@link PayrollLine}'a o dönem için eklenmiş somut
 * bir kalem (örn. "İkramiye - 2.500 TL"). {@code amount} kullanıcının girdiği ham tutar;
 * {@code taxableAmount}/{@code exemptAmount} her {@code recalculateLine}'da tanımın {@link
 * PayrollTaxTreatment}'ına göre YENİDEN hesaplanıp üzerine yazılır (şeffaflık için saklanır -
 * satır-detay modalında "istisna X, vergiye tabi Y" olarak gösterilir).
 */
@Entity
@Table(name = "payroll_line_items")
@Getter
@Setter
@NoArgsConstructor
public class PayrollLineItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payroll_line_id", nullable = false)
    private Long payrollLineId;

    @Column(name = "item_definition_id", nullable = false)
    private Long itemDefinitionId;

    @Column(name = "amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "taxable_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal taxableAmount = BigDecimal.ZERO;

    @Column(name = "exempt_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal exemptAmount = BigDecimal.ZERO;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();
}
