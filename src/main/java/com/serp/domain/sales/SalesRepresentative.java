package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi master-data kartı. Satış Teklifi ve
 * Satış Siparişi formlarındaki "Plasiyer" dropdown'ının veri kaynağıdır ({@code
 * sales_representative_id} mantıksal referansı - {@code Driver} kartı deseniyle AYNI).
 */
@Entity
@Table(name = "sales_representatives")
@Getter
@Setter
@NoArgsConstructor
public class SalesRepresentative {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** Plasiyer Kodu (PLS-001) - atomik üretilir ya da elle girilir; (company_id, code) benzersiz. */
    @Column(nullable = false, length = 30)
    private String code;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    /** TC No / VKN - yasal/prim takibi, opsiyonel. */
    @Column(name = "national_id", length = 20)
    private String nationalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", nullable = false, length = 10)
    private EmploymentType employmentType = EmploymentType.INTERNAL;

    @Column(length = 30)
    private String phone;

    @Column(length = 255)
    private String email;

    /** Sorumlu Bölge / Şehir. */
    @Column(length = 150)
    private String region;

    /** Prim Oranı (%). */
    @Column(name = "commission_rate", precision = 5, scale = 2, nullable = false)
    private BigDecimal commissionRate = BigDecimal.ZERO;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
