package com.serp.domain.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-Serbest Meslek Makbuzu (SMM) veya
 * e-Müstahsil Makbuzu. Firma bir serbest meslek erbabına/çiftçiye ödeme yapar; GVK 94 gelir
 * vergisi stopajı keser. SMM'de ayrıca %20 KDV sorumlu sıfatıyla indirilir.
 */
@Entity
@Table(name = "professional_receipts")
@Getter
@Setter
@NoArgsConstructor
public class ProfessionalReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** SMM | MUSTAHSIL */
    @Column(name = "receipt_type", nullable = false, length = 15)
    private String receiptType;

    @Column(name = "receipt_number", nullable = false, length = 50)
    private String receiptNumber;

    @Column(name = "receipt_date", nullable = false)
    private LocalDate receiptDate;

    @Column(name = "party_name", nullable = false, length = 200)
    private String partyName;

    @Column(name = "party_tckn", length = 11)
    private String partyTckn;

    @Column(name = "party_id")
    private Long partyId;

    @Column(length = 300)
    private String description;

    @Column(name = "gross_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "withholding_rate", nullable = false, precision = 6, scale = 3)
    private BigDecimal withholdingRate;

    @Column(name = "withholding_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal withholdingAmount = BigDecimal.ZERO;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal vatRate = BigDecimal.ZERO;

    @Column(name = "vat_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatAmount = BigDecimal.ZERO;

    @Column(name = "net_payable", nullable = false, precision = 18, scale = 2)
    private BigDecimal netPayable = BigDecimal.ZERO;

    @Column(name = "expense_account", length = 20)
    private String expenseAccount;

    @Column(name = "cash_bank_account_id")
    private Long cashBankAccountId;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "reversal_entry_id")
    private Long reversalEntryId;

    /** bkz. PROGRESS madde 140 - TASLAK→ONAY yaşam döngüsü: DRAFT (muhasebe/kasa-banka bakiye
     * etkisi YOK) → POSTED (onayda parametrik yevmiye postalanır) → CANCELLED (ters kayıt). */
    @Column(nullable = false, length = 15)
    private String status = "DRAFT";

    @Column(length = 100)
    private String ettn;

    /** bkz. "Tüm e-Dönüşüm Modülleri" 2.A - e-belge yaşam döngüsü (status'tan ORTOGONAL, ADDITIVE):
     * NONE → PENDING (GİB'e gönderildi/cevap bekleniyor) → CONFIRMED (kesinleşti) | REJECTED | CANCELLED. */
    @Column(name = "edocument_status", nullable = false, length = 15)
    private String edocumentStatus = "NONE";

    @Column(name = "edocument_sent_at")
    private LocalDateTime edocumentSentAt;

    @Column(name = "edocument_error", columnDefinition = "text")
    private String edocumentError;

    @Column(name = "profile_type", length = 30)
    private String profileType;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
