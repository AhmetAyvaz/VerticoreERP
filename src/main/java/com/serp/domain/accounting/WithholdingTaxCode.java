package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 132 FAZ A / test_audit_results.md [TC-VERGI-003] - GİB KDV tevkifat
 * kodu (601-627) ve tevkifat kesri (pay/payda). Parametrik: oranlar tebliğ değişikliğinde
 * kullanıcı tarafından güncellenebilir. Fatura kalemine seçilen kod + kesir SNAPSHOT'ı
 * {@code invoice_items}'a yazılır (sonradan tabloda değişse belge etkilenmez).
 */
@Entity
@Table(name = "withholding_tax_codes")
@Getter
@Setter
@NoArgsConstructor
public class WithholdingTaxCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** GİB tevkifat kodu (ör. "601", "611", "618"). */
    @Column(nullable = false, length = 10)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    /** Tevkifat kesri payı (ör. 7 → 7/10). */
    @Column(nullable = false)
    private Integer numerator;

    /** Tevkifat kesri paydası (varsayılan 10). */
    @Column(nullable = false)
    private Integer denominator = 10;

    /** UBL-TR TaxTypeCode - KDV için "0015". */
    @Column(name = "tax_type_code", nullable = false, length = 4)
    private String taxTypeCode = "0015";

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
