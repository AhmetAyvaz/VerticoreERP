package com.serp.domain.report;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS.md madde 69 ("MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR
 * EKRANININ EKLENMESİ" - Rapor 1 "Strict Historical Currency Guard"). Global (şirkete özel
 * DEĞİL) TCMB satış kuru geçmişi - currency_code+rate_date bazında tek kayıt. TRY için hiç
 * satır tutulmaz (1 kabul edilir) - bkz. {@link com.serp.service.ExchangeRateService}.
 */
@Entity
@Table(name = "exchange_rates")
@Getter
@Setter
@NoArgsConstructor
public class ExchangeRate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "rate_date", nullable = false)
    private LocalDate rateDate;

    @Column(name = "selling_rate", nullable = false, precision = 18, scale = 6)
    private BigDecimal sellingRate;

    /** bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) - TCMB 4'lü kur seti: döviz alış,
     * efektif alış, efektif satış (null → {@code sellingRate}'e düşülür - geriye uyumlu). */
    @Column(name = "buying_rate", precision = 18, scale = 6)
    private BigDecimal buyingRate;
    @Column(name = "effective_buying", precision = 18, scale = 6)
    private BigDecimal effectiveBuying;
    @Column(name = "effective_selling", precision = 18, scale = 6)
    private BigDecimal effectiveSelling;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
