package com.serp.domain.hr;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı". {@code AccountMappingRule} (Cari, madde
 * "Hesap Eşleştirme Kuralları") / {@code ProductAccountMapping} (Stok, madde 235) İLE AYNI mimari:
 * belirli bir PERSONEL ya da DEPARTMAN için, bordronun belirli bir "hesap rolünün" (bkz. {@link
 * PayrollAccountRole} - PERSONEL_GIDERI/PERSONELE_BORCLAR/SGK_ISCI/... 15+ rol) sistemdeki sabit
 * hesabının yerine geçecek özel bir hesap kodu tanımlar. {@code dimensionValueId} bilinçli olarak
 * FK DEĞİL - {@code Employee.id} (PERSONEL) / {@code MasterDataItem.id} (DEPARTMAN, HR_DEPARTMENT
 * kategorisi) aynı id uzayını paylaşabileceğinden {@code dimensionType} ile ayırt edilir.
 */
@Entity
@Table(name = "payroll_account_mappings")
@Getter
@Setter
@NoArgsConstructor
public class PayrollAccountMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "dimension_type", nullable = false, length = 20)
    private PayrollAccountMappingDimensionType dimensionType;

    @Column(name = "dimension_value_id", nullable = false)
    private Long dimensionValueId;

    /** bkz. sınıf yorumu - {@link PayrollAccountRole#code()} değerlerinden biri. */
    @Column(name = "base_code", nullable = false, length = 50)
    private String baseCode;

    @Column(name = "target_account_code", nullable = false, length = 20)
    private String targetAccountCode;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
