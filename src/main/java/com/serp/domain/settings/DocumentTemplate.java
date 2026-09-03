package com.serp.domain.settings;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-036]) - kullanıcı düzeyinde belge şablonu
 * özelleştirme: logo (data URL), renk, alt not, KVKK aydınlatma metni, banka bilgileri,
 * kaşe/imza alanı, dil. Resmi şablonlar (EInvoiceOfficialTemplate/OfferOfficialTemplate)
 * bu ayarları okur.
 */
@Entity
@Table(name = "document_templates")
@Getter
@Setter
@NoArgsConstructor
public class DocumentTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** SALES_INVOICE / DELIVERY_NOTE / OFFER / PURCHASE_ORDER */
    @Column(name = "doc_type", nullable = false, length = 30)
    private String docType;

    @Column(name = "logo_data_url", columnDefinition = "TEXT")
    private String logoDataUrl;

    @Column(name = "primary_color", nullable = false, length = 9)
    private String primaryColor = "#1f2937";

    @Column(name = "accent_color", nullable = false, length = 9)
    private String accentColor = "#2563eb";

    @Column(name = "footer_note", columnDefinition = "TEXT")
    private String footerNote;

    @Column(name = "kvkk_text", columnDefinition = "TEXT")
    private String kvkkText;

    @Column(name = "bank_info", columnDefinition = "TEXT")
    private String bankInfo;

    @Column(name = "show_signature_area", nullable = false)
    private Boolean showSignatureArea = true;

    @Column(name = "signature_label", nullable = false, length = 120)
    private String signatureLabel = "Kaşe / İmza";

    @Column(name = "doc_language", nullable = false, length = 5)
    private String docLanguage = "TR";

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "updated_by")
    private Long updatedBy;
}
