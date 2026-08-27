package com.serp.domain.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN) VE YEVMİYE OTOMASYONU ENTEGRASYONU" master promptu
 * (AUDIT_REPORT.md bulgu 2.3). Cariden BAĞIMSIZ, iki kendi kasa/banka hesabı arasındaki
 * transfer - {@code cari_movements}'a HİÇ kayıt atılmaz (bkz. GÖREV bölüm 3 "Cari İzolasyonu"),
 * yalnızca iki {@link CashBankAccount#currentBalance} ve bir {@link
 * com.serp.domain.accounting.JournalEntry} güncellenir. */
@Entity
@Table(name = "internal_transfers")
@Getter
@Setter
@NoArgsConstructor
public class InternalTransfer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "transfer_number", nullable = false, length = 50)
    private String transferNumber;

    @Column(name = "transfer_date", nullable = false)
    private LocalDate transferDate;

    @Column(name = "source_account_id", nullable = false)
    private Long sourceAccountId;

    @Column(name = "target_account_id", nullable = false)
    private Long targetAccountId;

    @Column(precision = 18, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private InternalTransferStatus status = InternalTransferStatus.COMPLETED;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
