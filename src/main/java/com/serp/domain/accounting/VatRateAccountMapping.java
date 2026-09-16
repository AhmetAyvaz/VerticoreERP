package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban Bazlı Hesap Yönlendirmesi. KDV hesabı
 * ({@code VatRateAccountRouter}) bugüne kadar TAMAMEN {@code taban + "." + oran} formülüyle
 * hesaplanıyordu; bu tablo belirli bir (taban, oran) çifti için o formülün yerine geçecek özel
 * bir hesap kodu tanımlar - Cari (madde 225) ve ÖTV/ÖİV (madde 228) ile AYNI "override tablosu +
 * formüle/varsayılana fallback" deseni.
 */
@Entity
@Table(name = "vat_rate_account_mappings")
@Getter
@Setter
@NoArgsConstructor
public class VatRateAccountMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** '600'/'391'/'153'/'191'/'610' - bkz. {@code VatRateSubAccountToken.KNOWN}. */
    @Column(name = "base_code", nullable = false, length = 10)
    private String baseCode;

    /** Tam sayı oran (%20 -> 20) - {@code VatSubAccounts.suffix}'in AYNI normalizasyonu. */
    @Column(name = "rate_percent", nullable = false)
    private Integer ratePercent;

    @Column(name = "target_account_code", nullable = false, length = 20)
    private String targetAccountCode;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
