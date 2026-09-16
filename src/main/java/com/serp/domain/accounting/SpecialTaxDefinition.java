package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" (Muhasebe > Tanımlamalar).
 * Ürün formundaki ÖTV/ÖİV alanlarının seçildiği tanım tablosu; {@link com.serp.service.SpecialTaxCalculator}
 * nispi (%) ve maktu (₺/ana birim) tutarı BİRLİKTE topladığından ikisi de burada taşınır.
 */
@Entity
@Table(name = "special_tax_definitions")
@Getter
@Setter
@NoArgsConstructor
public class SpecialTaxDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    /** GİB ÖTV liste no (I / II-A / III / IV vb.), opsiyonel. */
    @Column(name = "gib_list_no", length = 20)
    private String gibListNo;

    @Column(name = "rate_percent", precision = 9, scale = 4, nullable = false)
    private BigDecimal ratePercent = BigDecimal.ZERO;

    @Column(name = "fixed_amount", precision = 18, scale = 4, nullable = false)
    private BigDecimal fixedAmount = BigDecimal.ZERO;

    /** bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - OPSİYONEL, tanımlamazsan
     * {@link com.serp.engine.SpecialTaxAccountRouter} varsayılan 360.05'e düşer (Cari'nin aksine
     * burada ZORUNLU DEĞİL). */
    @Column(name = "account_code", length = 20)
    private String accountCode;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
