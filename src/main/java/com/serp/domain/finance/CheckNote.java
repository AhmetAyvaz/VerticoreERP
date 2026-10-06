package com.serp.domain.finance;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "checks_notes")
@Getter
@Setter
@NoArgsConstructor
public class CheckNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "instrument_type", nullable = false, length = 10)
    private InstrumentType instrumentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CheckDirection direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 10)
    private PartyType partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "instrument_number", length = 50)
    private String instrumentNumber;

    @Column(name = "bank_name")
    private String bankName;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(precision = 18, scale = 2, nullable = false)
    private BigDecimal amount;

    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dövizli çek/senet. Nominal para birimi
     * (TRY ise yerli). Dönem sonu FX değerlemesinde {@code exchangeRate} "deftere alınan kur"dur. */
    @Column(length = 3, nullable = false)
    private String currency = "TRY";

    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private CheckStatus status = CheckStatus.PORTFOYDE;

    /** Girisde opsiyonel; TAHSIL_EDILDI'ye gecerken "Tahsilat Bankasi" olarak ZORUNLU hale
     * gelir (bkz. GOREV bolum 3 - "Dynamic Virman"), paranin girdigi/ciktigi kasa/banka
     * kartidir. */
    @Column(name = "cash_bank_account_id")
    private Long cashBankAccountId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    /** Idempotency-Key (bkz. GOREV bolum 6). */
    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    /** TAHSIL_EDILDI virman fisinin id'si (izlenebilirlik). */
    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    /** Ciro edildiyse çekin devredildiği tedarikçi ve ciro yevmiyesi (V249). */
    @Column(name = "endorsed_supplier_id")
    private Long endorsedSupplierId;

    @Column(name = "endorsement_journal_entry_id")
    private Long endorsementJournalEntryId;

    /** bkz. V352 - diğer ERP'lerdeki çek/senet ayrıntısı. */
    @Column(name = "branch_name", length = 100)
    private String branchName;

    @Column(name = "account_no", length = 40)
    private String accountNo;

    @Column(name = "drawer_name", length = 200)
    private String drawerName;

    @Column(name = "drawer_tax_no", length = 20)
    private String drawerTaxNo;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "issue_place", length = 100)
    private String issuePlace;

    @Column(name = "guarantor_name", length = 200)
    private String guarantorName;
}
