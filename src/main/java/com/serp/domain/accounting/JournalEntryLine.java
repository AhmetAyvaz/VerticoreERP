package com.serp.domain.accounting;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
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

    /** bkz. GÖREV bölüm 3.B.4 (madde 47) - Belge Tipi/Tarihi/No. */
    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", length = 20)
    private JournalDocumentType documentType;

    @Column(name = "document_date")
    private LocalDate documentDate;

    @Column(name = "document_number", length = 50)
    private String documentNumber;

    /** bkz. GÖREV bölüm 3.B.6 - hesap kodu 120 ile başlıyorsa CUSTOMER, 320 ile başlıyorsa
     * SUPPLIER olarak doldurulur; diğer hesaplarda ikisi de NULL kalır. */
    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", length = 20)
    private PartyType partyType;

    @Column(name = "party_id")
    private Long partyId;

    // bkz. AUDIT_REPORT.md bulgu 1.1 - kullanıcı talimatı: "yevmiye fişinde satırlara
    // seçilebilmesi için para birimi getirilmesi ve otomatik kur hesaplansın". debit/credit
    // HER ZAMAN TL (ledger para birimi, Mizan/Bilanço bunları kullanır) - original_* alanları
    // yalnızca izlenebilirlik/görüntüleme amaçlıdır (bkz. JournalPostingService#convertToTry,
    // PaymentController#applyExchangeRateDifference).
    @Column(name = "original_currency", length = 3)
    private String originalCurrency;

    @Column(name = "original_amount", precision = 18, scale = 2)
    private BigDecimal originalAmount;

    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    /** bkz. PROGRESS madde 127 FAZ 1 (V87) - e-Defter satır seviyesi müteselsil no (spec §16).
     * Fiş seviyesi {@code JournalEntry.edefterJournalNumber}'dan AYRI. Numaralandırma motoru
     * doldurur; LOCKED sonrası değiştirilemez. Nullable. */
    @Column(name = "edefter_line_number")
    private Long edefterLineNumber;
}
