package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.report.ExchangeRate;
import com.serp.repository.ExchangeRateRepository;
import com.serp.service.pricing.PricingCurrencyService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 2 - Currency Engine entegrasyonu. Gerçek {@code exchange_rates}
 * tablosu + mevcut {@link com.serp.service.ExchangeRateService} (madde 69) yeniden kullanılır;
 * paralel motor YOK. {@code @Transactional} rollback - seed edilen kurlar test sonrası silinir.
 */
@SpringBootTest
@Transactional
class PricingCurrencyServiceFaz2IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired PricingCurrencyService currency;
    @Autowired ExchangeRateRepository exchangeRateRepository;

    private void seedRate(String code, LocalDate date, String rate) {
        ExchangeRate r = new ExchangeRate();
        r.setCurrencyCode(code);
        r.setRateDate(date);
        r.setSellingRate(new BigDecimal(rate));
        exchangeRateRepository.saveAndFlush(r);
    }

    @Test
    void sameCurrency_isIdentity_rateOne() {
        LocalDate d = LocalDate.of(2026, 3, 10);
        assertThat(currency.rate(COMPANY, "TRY", "TRY", d)).isEqualByComparingTo("1");
        assertThat(currency.rate(COMPANY, "USD", "USD", d)).isEqualByComparingTo("1");
        assertThat(currency.convert(COMPANY, new BigDecimal("123.45"), "USD", "USD", d)).isEqualByComparingTo("123.45");
        // null -> TRY normalize
        assertThat(currency.convert(COMPANY, new BigDecimal("500"), null, null, d)).isEqualByComparingTo("500");
    }

    @Test
    void usdToTry_andBack_usesSeededRate() {
        LocalDate d = LocalDate.of(2026, 3, 12);
        seedRate("USD", d, "40.000000");

        assertThat(currency.rate(COMPANY, "USD", "TRY", d)).isEqualByComparingTo("40");
        assertThat(currency.convert(COMPANY, new BigDecimal("100"), "USD", "TRY", d)).isEqualByComparingTo("4000");

        // ters yön: 4000 TRY -> 100 USD
        assertThat(currency.convert(COMPANY, new BigDecimal("4000"), "TRY", "USD", d)).isEqualByComparingTo("100");
        assertThat(currency.rate(COMPANY, "TRY", "USD", d)).isEqualByComparingTo("0.025"); // 1/40
    }

    @Test
    void crossCurrency_usdToEur_bridgesThroughTry() {
        LocalDate d = LocalDate.of(2026, 3, 15);
        seedRate("USD", d, "40.00");
        seedRate("EUR", d, "44.00");
        // 110 USD = 4400 TRY = 100 EUR
        assertThat(currency.convert(COMPANY, new BigDecimal("110"), "USD", "EUR", d)).isEqualByComparingTo("100");
    }

    @Test
    void holidayException_weekendDate_usesPriorBusinessDayRate() {
        LocalDate friday = LocalDate.of(2026, 3, 13);   // Cuma
        LocalDate sunday = LocalDate.of(2026, 3, 15);    // Pazar (kur yok)
        seedRate("GBP", friday, "50.00");
        // Pazar için sorulduğunda Cuma kuru kullanılır (findLatestOnOrBefore)
        assertThat(currency.rate(COMPANY, "GBP", "TRY", sunday)).isEqualByComparingTo("50");
        assertThat(currency.convert(COMPANY, new BigDecimal("2"), "GBP", "TRY", sunday)).isEqualByComparingTo("100");
    }

    @Test
    void missingRate_throws() {
        LocalDate d = LocalDate.of(2000, 1, 1); // bu tarihten önce hiç kur yok
        assertThatThrownBy(() -> currency.rate(COMPANY, "USD", "TRY", d))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Kur bulunamadi");
    }
}
