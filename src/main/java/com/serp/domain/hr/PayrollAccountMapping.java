package com.serp.domain.hr;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı". {@code AccountMappingRule} (Cari, madde
 * "Hesap Eşleştirme Kuralları") / {@code ProductAccountMapping} (Stok, madde 235) İLE AYNI mimari:
 * belirli bir PERSONEL, DEPARTMAN ya da ŞİRKET-GENELİ için, bordronun belirli bir "hesap rolünün"
 * (bkz. {@link PayrollAccountRole} - PERSONEL_GIDERI/PERSONELE_BORCLAR/SGK_ISCI/... 15 rol)
 * sistemdeki sabit hesabının yerine geçecek özel bir hesap kodu tanımlar. {@code dimensionValueId}
 * bilinçli olarak FK DEĞİL - {@code Employee.id} (PERSONEL) / {@code MasterDataItem.id} (DEPARTMAN,
 * HR_DEPARTMENT kategorisi) aynı id uzayını paylaşabileceğinden {@code dimensionType} ile ayırt
 * edilir; {@code SIRKET} için {@code dimensionValueId=0} sabit sentinel kullanılır (gerçek bir
 * varlığa bağlı değil - bkz. kullanıcının 2026-09-18 isteği: "sistem bu sayfalara göre çalışır,
 * hiçbir şey kodda kalmıyor" - bir rolün VARSAYILAN hesabı artık kod değişikliği/deploy GEREKMEDEN
 * bu sayfadan şirket bazında değiştirilebilir, {@link PayrollAccountRole#defaultAccountCode()}
 * yalnızca HİÇ SIRKET-geneli eşleştirme tanımlanmamışsa devreye giren son-çare değeridir).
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
