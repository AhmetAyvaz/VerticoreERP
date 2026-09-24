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
 *
 * <p>bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm A - {@code FX_RATE_POLICY}
 * (SAME_DAY/PREVIOUS_DAY_FIXED) şirket bazında burada, TEK bir yerde ({@link
 * #resolveEffectiveDate}) uygulanır - TÜM tüketiciler (fatura oluşturma, yevmiye postalama,
 * dönem-sonu değerleme, raporlar) aynı tarihi sorguladığında AYNI kuru görür; "bazı yerlerde
 * politika geçerli, bazılarında değil" tutarsızlığı böylece hiç oluşmaz. SAME_DAY (varsayılan)
 * eski davranışla BİREBİR aynı - TCMB günün kurunu yayınlar yayınlamaz (~15:30) o kullanılır.
 * PREVIOUS_DAY_FIXED - bugün tarihli TÜM sorgular bir önceki iş gününün (zaten bilinen, sabit)
 * kuruna yönlendirilir, gün içinde asla değişmez.
 */
@Service
public class ExchangeRateService {

    private final ExchangeRateRepository exchangeRateRepository;
    private final SystemParameterService systemParameterService;

    public ExchangeRateService(ExchangeRateRepository exchangeRateRepository, SystemParameterService systemParameterService) {
        this.exchangeRateRepository = exchangeRateRepository;
        this.systemParameterService = systemParameterService;
    }

    /** 1 birim {@code currencyCode}'un TRY karşılığı, {@code date} itibariyle (Kur Politikası +
     * Tatil Günü İstisnası uygulanmış). TRY için her zaman 1 döner. */
    public BigDecimal sellingRateInTry(Long companyId, String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        return latest(companyId, currencyCode, date).getSellingRate();
    }

    private com.serp.domain.report.ExchangeRate latest(Long companyId, String currencyCode, LocalDate date) {
        LocalDate effectiveDate = resolveEffectiveDate(companyId, date);
        return exchangeRateRepository
                .findLatestOnOrBefore(currencyCode.toUpperCase(), effectiveDate)
                .orElseThrow(() -> new IllegalStateException(
                        "Kur bulunamadı: " + currencyCode + " icin " + effectiveDate + " veya oncesinde hic kayıt yok"));
    }

    /** bkz. sınıf yorumu - {@code FX_RATE_POLICY}. Yalnızca {@code date} TAM OLARAK bugünse
     * (geçmiş tarihli bir sorguda belirsizlik yok, dokunulmaz) ve politika PREVIOUS_DAY_FIXED
     * ise bir gün geriye alınır. */
    private LocalDate resolveEffectiveDate(Long companyId, LocalDate date) {
        if (date == null || !date.isEqual(LocalDate.now())) {
            return date;
        }
        String policy = systemParameterService.getString(companyId, "FX_RATE_POLICY", "SAME_DAY");
        return "PREVIOUS_DAY_FIXED".equals(policy) ? date.minusDays(1) : date;
    }

    /** Belge, ödeme ve değerleme dönüşümlerinin tek kuru: TCMB döviz alış kuru (VUK 280 dönem sonu değerlemesi, KDV matrahı dönüşümü; ihracat tahsilatı). bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) - VUK
     * 280 alacak değerlemesi). Kayıtta yoksa satış kuruna düşülür. */
    public BigDecimal buyingRateInTry(Long companyId, String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        var r = latest(companyId, currencyCode, date);
        return r.getBuyingRate() != null && r.getBuyingRate().signum() > 0 ? r.getBuyingRate() : r.getSellingRate();
    }

    /** Efektif alış (nakit/efektif giriş). Yoksa döviz alış → satış. */
    public BigDecimal effectiveBuyingInTry(Long companyId, String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        var r = latest(companyId, currencyCode, date);
        if (r.getEffectiveBuying() != null && r.getEffectiveBuying().signum() > 0) {
            return r.getEffectiveBuying();
        }
        return r.getBuyingRate() != null && r.getBuyingRate().signum() > 0 ? r.getBuyingRate() : r.getSellingRate();
    }

    /** Efektif satış (nakit/efektif çıkış - ithalat efektif ödemesi). Yoksa satış kuru. */
    public BigDecimal effectiveSellingInTry(Long companyId, String currencyCode, LocalDate date) {
        if (currencyCode == null || "TRY".equalsIgnoreCase(currencyCode)) {
            return BigDecimal.ONE;
        }
        var r = latest(companyId, currencyCode, date);
        return r.getEffectiveSelling() != null && r.getEffectiveSelling().signum() > 0
                ? r.getEffectiveSelling() : r.getSellingRate();
    }

    /** {@code amount} tutarını (birimi {@code fromCurrency}), {@code date} itibariyle geçerli
     * kurlarla {@code toCurrency}'e çevirir - TRY her zaman köprü para birimidir. */
    public BigDecimal convert(Long companyId, BigDecimal amount, String fromCurrency, String toCurrency, LocalDate date) {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        String from = fromCurrency == null ? "TRY" : fromCurrency.toUpperCase();
        String to = toCurrency == null ? "TRY" : toCurrency.toUpperCase();
        if (from.equals(to)) {
            return amount;
        }
        BigDecimal tryAmount = amount.multiply(sellingRateInTry(companyId, from, date));
        if ("TRY".equals(to)) {
            return tryAmount;
        }
        return tryAmount.divide(sellingRateInTry(companyId, to, date), new MathContext(12));
    }
}
