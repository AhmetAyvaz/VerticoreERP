package com.serp.service;

import com.serp.repository.ExchangeRateRepository;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS.md madde 69 (Rapor 1 - "Strict Historical Currency Guard"). Her fatura, KENDİ
 * tarihi itibariyle TCMB satış kuruyla çevrilir (global olarak "bugünün kuru" ASLA
 * kullanılmaz); "Tatil Günü İstisnası" - o tam tarihte kur yayınlanmamışsa (hafta sonu/resmi
 * tatil) en yakın ÖNCEKİ iş gününün kuru kullanılır (bkz. ExchangeRateRepository#
 * findLatestOnOrBefore).
 */
@Service
public class ExchangeRateService {

    private final ExchangeRateRepository exchangeRateRepository;

    public ExchangeRateService(ExchangeRateRepository exchangeRateRepository) {
        this.exchangeRateRepository = exchangeRateRepository;
    }

    /** 1 birim {@code currencyCode}'un TRY karşılığı, {@code date} itibariyle (Tatil Günü
     * İstisnası uygulanmış). TRY için her zaman 1 döner. */
    public BigDecimal sellingRateInTry(String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        return exchangeRateRepository
                .findLatestOnOrBefore(currencyCode.toUpperCase(), date)
                .map(rate -> rate.getSellingRate())
                .orElseThrow(() -> new IllegalStateException(
                        "Kur bulunamadi: " + currencyCode + " icin " + date + " veya oncesinde hic kayit yok"));
    }

    /** {@code amount} tutarını (birimi {@code fromCurrency}), {@code date} itibariyle geçerli
     * kurlarla {@code toCurrency}'e çevirir - TRY her zaman köprü para birimidir. */
    public BigDecimal convert(BigDecimal amount, String fromCurrency, String toCurrency, LocalDate date) {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        String from = fromCurrency == null ? "TRY" : fromCurrency.toUpperCase();
        String to = toCurrency == null ? "TRY" : toCurrency.toUpperCase();
        if (from.equals(to)) {
            return amount;
        }
        BigDecimal tryAmount = amount.multiply(sellingRateInTry(from, date));
        if ("TRY".equals(to)) {
            return tryAmount;
        }
        return tryAmount.divide(sellingRateInTry(to, date), new MathContext(12));
    }
}
