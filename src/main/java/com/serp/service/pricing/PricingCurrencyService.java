package com.serp.service.pricing;

import com.serp.service.ExchangeRateService;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 126 - Pricing & Contract Engine, FAZ 2 "Currency Engine entegrasyonu".
 *
 * <p><b>MİMARİ UYARLAMA:</b> Bu ERP'de zaten kanıtlanmış bir {@link ExchangeRateService} VAR
 * (madde 69 - TCMB satış kuru + "Tatil Günü İstisnası"). Pricing Engine PARALEL bir kur motoru
 * KURMAZ; bu ince servis yalnızca kur çevrimini pricing bağlamına açar (belge tarihi kur tarihi
 * olarak kullanılır) ve snapshot'a yazılacak {@code exchange_rate} değerini üretir.
 */
@Service
public class PricingCurrencyService {

    private static final MathContext MC = new MathContext(12, RoundingMode.HALF_UP);

    private final ExchangeRateService exchangeRateService;

    public PricingCurrencyService(ExchangeRateService exchangeRateService) {
        this.exchangeRateService = exchangeRateService;
    }

    /** 1 {@code from} biriminin {@code to} cinsinden karşılığı, {@code date} itibariyle (snapshot.exchange_rate). */
    public BigDecimal rate(Long companyId, String from, String to, LocalDate date) {
        String f = norm(from);
        String t = norm(to);
        if (f.equals(t)) {
            return BigDecimal.ONE;
        }
        return exchangeRateService.convert(companyId, BigDecimal.ONE, f, t, date == null ? LocalDate.now() : date).round(MC);
    }

    /** {@code amount} ({@code from} para birimi) → {@code to} para birimi, {@code date} kurlarıyla. */
    public BigDecimal convert(Long companyId, BigDecimal amount, String from, String to, LocalDate date) {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        return exchangeRateService.convert(companyId, amount, norm(from), norm(to), date == null ? LocalDate.now() : date);
    }

    private static String norm(String c) {
        return (c == null || c.isBlank()) ? "TRY" : c.trim().toUpperCase();
    }
}
