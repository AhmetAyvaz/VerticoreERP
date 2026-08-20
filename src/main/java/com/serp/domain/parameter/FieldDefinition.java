package com.serp.domain.parameter;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. serp-spec.md SS0.1 ("Kurulum ekrani - Alan/Surec ayrimi"), SS4,
 * SS4.1, SS4.2, SS13. Bir ekrandaki tek bir alanin gorunurlugunu/
 * zorunlulugunu/kisitini tanimlar - system_parameters'taki surec/davranis
 * parametrelerinden farkli olarak insan-okur (screen_label, field_label).
 */
@Entity
@Table(name = "field_definitions")
@Getter
@Setter
@NoArgsConstructor
public class FieldDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "screen_key", nullable = false, length = 100)
    private String screenKey;

    @Column(name = "screen_label", nullable = false)
    private String screenLabel;

    @Column(name = "field_key", nullable = false, length = 100)
    private String fieldKey;

    @Column(name = "field_label", nullable = false)
    private String fieldLabel;

    /** [EKLENDI] Kurulum "Alan Ayarlari" tablosunda field_label yaninda ayri "Aciklama" sutunu. */
    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "field_scope", length = 20)
    private FieldScope fieldScope = FieldScope.HEADER;

    @Enumerated(EnumType.STRING)
    @Column(name = "field_type", nullable = false, length = 20)
    private FieldType fieldType;

    /** [EKLENDI] field_type=DROPDOWN icin virgulle ayrilmis secenek listesi. */
    @Column(name = "dropdown_options", columnDefinition = "TEXT")
    private String dropdownOptions;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "is_required")
    private Boolean isRequired = false;

    @Column(name = "min_value", precision = 18, scale = 2)
    private BigDecimal minValue;

    @Column(name = "max_value", precision = 18, scale = 2)
    private BigDecimal maxValue;

    @Column(name = "exact_length")
    private Integer exactLength;

    @Column(name = "format_pattern", length = 100)
    private String formatPattern;

    @Column(name = "show_in_report")
    private Boolean showInReport = true;

    @Column(name = "display_order")
    private Integer displayOrder = 0;

    /** [EKLENDI] SYS_DELETE_POLICY ile tutarli soft-delete (diger tum tablolarda var). */
    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    /** [EKLENDI] true ise is_active Kurulum ekranindan/API'den degistirilemez (bkz. V11). */
    @Column(name = "is_locked")
    private Boolean isLocked = false;

    /** [EKLENDI] doluysa etkin zorunluluk bu alanin degil, referans alanin uzunluguna gore hesaplanir. */
    @Column(name = "conditional_on_field_key", length = 100)
    private String conditionalOnFieldKey;

    @Column(name = "conditional_length_required")
    private Integer conditionalLengthRequired;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
