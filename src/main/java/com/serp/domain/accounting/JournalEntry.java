package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "journal_entries")
@Getter
@Setter
@NoArgsConstructor
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. PROGRESS madde 131 (test.md GAP-16) - eşzamanlı düzenleme/storno koruması. */
    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "entry_number", nullable = false, length = 50)
    private String entryNumber;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", length = 30)
    private JournalEntryType entryType;

    /** bkz. PROGRESS madde 114 (System Refactoring) bölüm 5 - VUK 225 Fiş Tipi (Journal Voucher
     * Type): ACILIS / TAHSIL / TEDIYE / MAHSUP / KAPANIS. {@code entryType}'dan AYRI tutulur -
     * {@code entryType==OTOMATIK} guard'ları (düzenleme/silme/storno kilidi) korunur; bu alan
     * yalnızca "Fiş Tipi" sütununu ve smart-routing'i (100 KASA hesabının Borç/Alacak konumuna
     * göre) besler. Manuel fişte {@code entryType} ile aynıdır; otomatik fişte {@link
     * com.serp.service.JournalVoucherTypeResolver} tarafından satırlara bakılarak hesaplanır. */
    @Enumerated(EnumType.STRING)
    @Column(name = "voucher_type", length = 20)
    private JournalVoucherType voucherType;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_event", length = 50)
    private PostingEventType sourceEvent;

    @Column(name = "source_document_id")
    private Long sourceDocumentId;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    /** bkz. GÖREV bölüm 5.C (madde 48) - bu fiş BAŞKA bir fişin Ters Kaydı (Storno) ise o fişin
     * id'sini tutar; çift-storno'yu engellemek ve Detay ekranında ilişkiyi göstermek içindir. */
    @Column(name = "reversal_of_entry_id")
    private Long reversalOfEntryId;

    /** bkz. PHASE 1 (Muhasebe Altyapısı) - {@link JournalStatus}. V27 ile eklendi, mevcut
     * kayıtlar DEFAULT 'POSTED' ile geriye dönük tutarlı kaldı. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private JournalStatus status = JournalStatus.POSTED;

    /** bkz. PROGRESS madde 127 FAZ 1 (V87) - e-Defter MÜTESELSİL yevmiye numarası (spec §14-17).
     * {@code entry_number} (formatlı string) ile KARIŞTIRILMASIN. e-Defter numaralandırma motoru
     * (FAZ 5) doldurur; dönem LOCKED olduktan sonra DEĞİŞTİRİLEMEZ (spec §17). Nullable - mevcut
     * tüm posting/report akışları görmezden gelir. */
    @Column(name = "edefter_journal_number")
    private Long edefterJournalNumber;

    @Column(name = "edefter_period_id")
    private Long edefterPeriodId;

    @OneToMany(mappedBy = "journalEntry", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<JournalEntryLine> lines = new ArrayList<>();

    public void addLine(JournalEntryLine line) {
        line.setJournalEntry(this);
        lines.add(line);
    }
}
