package com.serp.web;

import com.serp.domain.report.ExchangeRate;
import com.serp.repository.ExchangeRateRepository;
import com.serp.service.ExchangeRateService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. AUDIT_REPORT.md bulgu 1.1 + PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) - kur sorgu +
 * 4'lü kur seti (döviz/efektif alış-satış) giriş/liste ekranı. */
@RestController
@RequestMapping("/api/exchange-rates")
public class ExchangeRateController {

    private final ExchangeRateService exchangeRateService;
    private final ExchangeRateRepository exchangeRateRepository;

    public ExchangeRateController(ExchangeRateService exchangeRateService,
            ExchangeRateRepository exchangeRateRepository) {
        this.exchangeRateService = exchangeRateService;
        this.exchangeRateRepository = exchangeRateRepository;
    }

    @GetMapping("/rate")
    public BigDecimal rate(@RequestParam String currency, @RequestParam(required = false) LocalDate date) {
        return exchangeRateService.sellingRateInTry(currency, date == null ? LocalDate.now() : date);
    }

    /** 4'lü kur seti (belirtilen tarih itibarıyla, forward-fill uygulanmış). */
    @GetMapping("/set")
    public Map<String, Object> rateSet(@RequestParam String currency, @RequestParam(required = false) LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("currency", currency.toUpperCase());
        m.put("date", d);
        m.put("selling", exchangeRateService.sellingRateInTry(currency, d));
        m.put("buying", exchangeRateService.buyingRateInTry(currency, d));
        m.put("effectiveBuying", exchangeRateService.effectiveBuyingInTry(currency, d));
        m.put("effectiveSelling", exchangeRateService.effectiveSellingInTry(currency, d));
        return m;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false, defaultValue = "60") int days) {
        return exchangeRateRepository
                .findByRateDateGreaterThanEqualOrderByRateDateDescCurrencyCodeAsc(LocalDate.now().minusDays(days))
                .stream().map(ExchangeRateController::view).toList();
    }

    @PostMapping
    @Transactional
    public Map<String, Object> upsert(@RequestBody Map<String, Object> body) {
        String currency = String.valueOf(body.get("currencyCode")).toUpperCase();
        LocalDate date = LocalDate.parse(String.valueOf(body.get("rateDate")));
        ExchangeRate r = exchangeRateRepository.findByCurrencyCodeAndRateDate(currency, date)
                .orElseGet(() -> {
                    ExchangeRate n = new ExchangeRate();
                    n.setCurrencyCode(currency);
                    n.setRateDate(date);
                    n.setCreatedAt(java.time.LocalDateTime.now());
                    return n;
                });
        r.setSellingRate(dec(body.get("sellingRate")));
        r.setBuyingRate(decOrNull(body.get("buyingRate")));
        r.setEffectiveBuying(decOrNull(body.get("effectiveBuying")));
        r.setEffectiveSelling(decOrNull(body.get("effectiveSelling")));
        return view(exchangeRateRepository.save(r));
    }

    private static Map<String, Object> view(ExchangeRate r) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", r.getId());
        m.put("currencyCode", r.getCurrencyCode());
        m.put("rateDate", r.getRateDate());
        m.put("sellingRate", r.getSellingRate());
        m.put("buyingRate", r.getBuyingRate());
        m.put("effectiveBuying", r.getEffectiveBuying());
        m.put("effectiveSelling", r.getEffectiveSelling());
        return m;
    }

    private static BigDecimal dec(Object o) {
        return new BigDecimal(String.valueOf(o));
    }

    private static BigDecimal decOrNull(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : new BigDecimal(String.valueOf(o));
    }
}
