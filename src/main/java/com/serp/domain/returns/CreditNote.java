package com.serp.domain.returns;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "credit_notes")
@Getter
@Setter
@NoArgsConstructor
public class CreditNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Direction direction;

    /** direction'a gore invoices.id ya da purchase_invoices.id (uygulama katmaninda cozumlenir) */
    @Column(name = "original_invoice_id")
    private Long originalInvoiceId;

    @Column(name = "credit_note_number", nullable = false, length = 50)
    private String creditNoteNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 10)
    private PartyType partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "credit_note_date", nullable = false)
    private LocalDate creditNoteDate;

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DocumentStatus status = DocumentStatus.DRAFT;

    @Column(name = "net_total", precision = 18, scale = 2)
    private BigDecimal netTotal;

    @Column(name = "vat_total", precision = 18, scale = 2)
    private BigDecimal vatTotal;

    @Column(name = "grand_total", precision = 18, scale = 2)
    private BigDecimal grandTotal;

    /** bkz. PROGRESS madde 205 - canlı bulgu: bu belgede hiç currency/exchange_rate alanı yoktu -
     * {@code Invoice}/{@code PurchaseInvoice}'daki AYNI iki alan (dövizli bir orijinal faturaya
     * karşı kesilen iade, faturanın KENDİ para birimini taşır - "TRY" varsayılanı yerel iadeler
     * için doğru kalır). */
    @Column(length = 3)
    private String currency = "TRY";

    /** Belge para birimi TL değilse iade tarihindeki TCMB satış kuru snapshot'ı. */
    @Column(name = "exchange_rate", precision = 18, scale = 6)
    private BigDecimal exchangeRate;

    /** Alıştan iade (Direction.PURCHASE): IADE tipli e-fatura gönderim durumu (bkz. ReturnEInvoiceService). */
    @Enumerated(EnumType.STRING)
    @Column(name = "efatura_status", nullable = false, length = 20)
    private com.serp.domain.common.EfaturaStatus efaturaStatus = com.serp.domain.common.EfaturaStatus.NONE;

    @Column(name = "efatura_uuid", length = 100)
    private String efaturaUuid;

    @Column(name = "gib_invoice_number", length = 30)
    private String gibInvoiceNumber;

    @Column(name = "efatura_provider", length = 30)
    private String efaturaProvider;

    @Column(name = "efatura_send_error", columnDefinition = "TEXT")
    private String efaturaSendError;

    @Column(name = "efatura_sent_at")
    private LocalDateTime efaturaSentAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    @OneToMany(mappedBy = "creditNote", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CreditNoteItem> items = new ArrayList<>();
}
