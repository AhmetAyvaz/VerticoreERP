package com.serp.domain.accounting;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-046]) - GİB KDV istisna / özel matrah gerekçe
 * kod listesi (301 ihracat, 351 diplomatik ...). Parametrik: kullanıcı ekleyip düzenleyebilir.
 */
@Entity
@Table(name = "tax_exemption_reasons")
@Getter
@Setter
@NoArgsConstructor
public class TaxExemptionReason {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 10)
    private String code;

    @Column(nullable = false, length = 300)
    private String name;

    /** ISTISNA | IHRACAT | OZELMATRAH | TEVKIFAT */
    @Column(name = "applies_to", nullable = false, length = 20)
    private String appliesTo = "ISTISNA";

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
