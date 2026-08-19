package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "journal_entry_lines")
@Getter
@Setter
@NoArgsConstructor
public class JournalEntryLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "journal_entry_id")
    private JournalEntry journalEntry;

    @Column(name = "account_code", nullable = false, length = 20)
    private String accountCode;

    private String description;

    @Column(precision = 18, scale = 2)
    private BigDecimal debit = BigDecimal.ZERO;

    @Column(precision = 18, scale = 2)
    private BigDecimal credit = BigDecimal.ZERO;
}
