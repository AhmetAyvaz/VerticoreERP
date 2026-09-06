package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.repository.ExchangeRateRepository;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 144/2 - TCMB XML ayrıştırma + upsert (ağ çağrısı OLMADAN, sabit fixture ile).
 */
@SpringBootTest
@Transactional
class TcmbExchangeRateServiceTest {

    @Autowired TcmbExchangeRateService service;
    @Autowired ExchangeRateRepository exchangeRateRepository;

    private static final String XML = """
        <?xml version="1.0" encoding="UTF-8"?>
        <Tarih_Date Tarih="04.09.2026" Date="09/04/2026" Bulten_No="2026/166">
          <Currency CrossOrder="0" Kod="USD" CurrencyCode="USD">
            <Unit>1</Unit><Isim>ABD DOLARI</Isim>
            <ForexBuying>48.2326</ForexBuying><ForexSelling>48.3195</ForexSelling>
            <BanknoteBuying>48.1988</BanknoteBuying><BanknoteSelling>48.3920</BanknoteSelling>
          </Currency>
          <Currency CrossOrder="8" Kod="JPY" CurrencyCode="JPY">
            <Unit>100</Unit><Isim>JAPON YENI</Isim>
            <ForexBuying>3200.00</ForexBuying><ForexSelling>3260.00</ForexSelling>
            <BanknoteBuying>3180.00</BanknoteBuying><BanknoteSelling>3280.00</BanknoteSelling>
          </Currency>
          <Currency CrossOrder="99" Kod="ZZZ" CurrencyCode="ZZZ">
            <Unit>1</Unit><Isim>TAKIPSIZ</Isim>
            <ForexBuying>1.0</ForexBuying><ForexSelling>1.0</ForexSelling>
          </Currency>
        </Tarih_Date>
        """;

    @Test
    void parsesXml_perUnit_andUpsertsOnlyTrackedCurrencies() {
        TcmbExchangeRateService.SyncResult r = service.parseAndUpsert(XML, Set.of("USD", "JPY"));

        assertThat(r.rateDate()).isEqualTo(LocalDate.of(2026, 9, 4));
        assertThat(r.upserted()).isEqualTo(2);
        assertThat(r.currencies()).containsExactlyInAnyOrder("USD", "JPY");

        var usd = exchangeRateRepository.findByCurrencyCodeAndRateDate("USD", LocalDate.of(2026, 9, 4)).orElseThrow();
        assertThat(usd.getSellingRate()).isEqualByComparingTo("48.3195");
        assertThat(usd.getBuyingRate()).isEqualByComparingTo("48.2326");
        assertThat(usd.getEffectiveBuying()).isEqualByComparingTo("48.1988");
        assertThat(usd.getEffectiveSelling()).isEqualByComparingTo("48.3920");

        // JPY Unit=100 → birim başına bölünür
        var jpy = exchangeRateRepository.findByCurrencyCodeAndRateDate("JPY", LocalDate.of(2026, 9, 4)).orElseThrow();
        assertThat(jpy.getSellingRate()).isEqualByComparingTo("32.60");
        assertThat(jpy.getBuyingRate()).isEqualByComparingTo("32.00");

        // takip edilmeyen ZZZ yazılmadı
        assertThat(exchangeRateRepository.findByCurrencyCodeAndRateDate("ZZZ", LocalDate.of(2026, 9, 4))).isEmpty();
    }

    @Test
    void secondRun_isIdempotent_updatesInPlace() {
        service.parseAndUpsert(XML, Set.of("USD"));
        long before = exchangeRateRepository.count();
        service.parseAndUpsert(XML.replace("48.3195", "49.0000"), Set.of("USD"));
        assertThat(exchangeRateRepository.count()).isEqualTo(before);
        assertThat(exchangeRateRepository.findByCurrencyCodeAndRateDate("USD", LocalDate.of(2026, 9, 4)).orElseThrow()
                .getSellingRate()).isEqualByComparingTo("49.0000");
    }
}
