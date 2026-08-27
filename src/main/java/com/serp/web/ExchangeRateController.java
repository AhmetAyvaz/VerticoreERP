package com.serp.web;

import com.serp.service.ExchangeRateService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. AUDIT_REPORT.md bulgu 1.1 - "otomatik kur hesaplansın": manuel Yevmiye Fişi formundaki
 * "Kur Getir" butonu (bkz. JournalEntryForm.tsx) ve İç Transfer/diğer ekranların TCMB satış
 * kurunu (Tatil Günü İstisnası uygulanmış) sorgulaması için ince bir REST katmanı - {@link
 * ExchangeRateService} zaten vardı, yalnızca hiçbir controller'dan dışarı açılmamıştı. */
@RestController
@RequestMapping("/api/exchange-rates")
public class ExchangeRateController {

    private final ExchangeRateService exchangeRateService;

    public ExchangeRateController(ExchangeRateService exchangeRateService) {
        this.exchangeRateService = exchangeRateService;
    }

    @GetMapping("/rate")
    public BigDecimal rate(@RequestParam String currency, @RequestParam(required = false) LocalDate date) {
        return exchangeRateService.sellingRateInTry(currency, date == null ? LocalDate.now() : date);
    }
}
