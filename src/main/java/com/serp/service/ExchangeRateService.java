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
        return latest(currencyCode, date).getSellingRate();
    }

    private com.serp.domain.report.ExchangeRate latest(String currencyCode, LocalDate date) {
        return exchangeRateRepository
                .findLatestOnOrBefore(currencyCode.toUpperCase(), date)
                .orElseThrow(() -> new IllegalStateException(
                        "Kur bulunamadi: " + currencyCode + " icin " + date + " veya oncesinde hic kayit yok"));
    }

    /** bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) - döviz alış kuru (ihracat tahsilatı, VUK
     * 280 alacak değerlemesi). Kayıtta yoksa satış kuruna düşülür. */
    public BigDecimal buyingRateInTry(String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        var r = latest(currencyCode, date);
        return r.getBuyingRate() != null && r.getBuyingRate().signum() > 0 ? r.getBuyingRate() : r.getSellingRate();
    }

    /** Efektif alış (nakit/efektif giriş). Yoksa döviz alış → satış. */
    public BigDecimal effectiveBuyingInTry(String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        var r = latest(currencyCode, date);
        if (r.getEffectiveBuying() != null && r.getEffectiveBuying().signum() > 0) {
            return r.getEffectiveBuying();
        }
        return r.getBuyingRate() != null && r.getBuyingRate().signum() > 0 ? r.getBuyingRate() : r.getSellingRate();
    }

    /** Efektif satış (nakit/efektif çıkış - ithalat efektif ödemesi). Yoksa satış kuru. */
    public BigDecimal effectiveSellingInTry(String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        var r = latest(currencyCode, date);
        return r.getEffectiveSelling() != null && r.getEffectiveSelling().signum() > 0
                ? r.getEffectiveSelling() : r.getSellingRate();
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
