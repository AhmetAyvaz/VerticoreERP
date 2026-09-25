package com.serp.domain.edocument;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * bkz. PROGRESS madde 156 - entegratörün gelen kutusundan çekilen ham e-Belge (e-Fatura /
 * e-Arşiv / e-İrsaliye). Gerçek {@code PurchaseInvoice} / (alış) {@code DeliveryNote} bundan
 * TÜRETİLİR; bu tablo belgenin nihai iş durumu DEĞİLDİR - yalnızca "gelen kutusu" staging'idir.
 *
 * <p>Idempotency: {@code (company_id, integrator_uuid)} UNIQUE (webhook + poll aynı belgeyi
 * getirebilir).
 */
@Entity
@Table(name = "inbound_edocuments")
@Getter
@Setter
@NoArgsConstructor
public class InboundEDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. [[version-field-merge-trap]] - null kalır (0L DEĞİL), aksi halde save() merge'e döner. */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_kind", nullable = false, length = 20)
    private InboundEDocumentKind documentKind;

    @Column(name = "integrator_uuid", nullable = false, length = 64)
    private String integratorUuid;

    @Column(name = "provider_code", length = 50)
    private String providerCode;

    @Column(length = 30)
    private String profile;

    @Column(name = "direction_hint", length = 20)
    private String directionHint = "IN";

    @Column(name = "sender_vkn", length = 11)
    private String senderVkn;

    @Column(name = "sender_title", length = 300)
    private String senderTitle;

    @Column(name = "sender_tax_office", length = 120)
    private String senderTaxOffice;

    @Column(name = "receiver_vkn", length = 11)
    private String receiverVkn;

    @Column(name = "document_number", length = 40)
    private String documentNumber;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(length = 3)
    private String currency = "TRY";

    @Column(name = "payable_amount", precision = 19, scale = 4)
    private BigDecimal payableAmount;

    @Column(name = "tax_total", precision = 19, scale = 4)
    private BigDecimal taxTotal;

    @Column(name = "line_extension_amount", precision = 19, scale = 4)
    private BigDecimal lineExtensionAmount;

    @Column(name = "raw_ubl_xml", nullable = false, columnDefinition = "text")
    private String rawUblXml;

    /** Ayrıştırılmış {@code PurchaseInvoiceDto} / {@code DeliveryNoteDto} önizlemesi (JSON). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parsed_json", columnDefinition = "jsonb")
    private String parsedJson;

    @Column(name = "parse_error", columnDefinition = "text")
    private String parseError;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InboundEDocumentStatus status = InboundEDocumentStatus.NEW;

    @Column(name = "matched_supplier_id")
    private Long matchedSupplierId;

    @Column(name = "matched_order_id")
    private Long matchedOrderId;

    /** bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme": tedarikçi+tarih penceresi+tutar
     * toleransına göre bulunan, elle girilmiş bir taslak {@code PurchaseInvoice} adayı (henüz
     * mühürlenmedi, kullanıcı onayı bekliyor - bkz. {@code InboundEDocumentStatus.MATCH_CANDIDATE}). */
    @Column(name = "matched_manual_invoice_id")
    private Long matchedManualInvoiceId;

    @Column(name = "all_lines_matched", nullable = false)
    private boolean allLinesMatched = false;

    @Column(name = "created_purchase_invoice_id")
    private Long createdPurchaseInvoiceId;

    @Column(name = "created_delivery_note_id")
    private Long createdDeliveryNoteId;

    /** Gelen IADE tipli fatura → satıştan iade (CreditNote, SALES) taslağı. */
    @Column(name = "created_credit_note_id")
    private Long createdCreditNoteId;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "reject_reason", columnDefinition = "text")
    private String rejectReason;

    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt = LocalDateTime.now();

    @Column(name = "parsed_at")
    private LocalDateTime parsedAt;

    @Column(name = "imported_at")
    private LocalDateTime importedAt;

    @Column(name = "imported_by")
    private Long importedBy;

    @Column(name = "integrator_marked_read_at")
    private LocalDateTime integratorMarkedReadAt;
}
