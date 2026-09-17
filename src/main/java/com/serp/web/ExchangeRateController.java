package com.serp.web;

import com.serp.domain.parameter.MasterDataItem;
import com.serp.domain.report.ExchangeRate;
import com.serp.repository.ExchangeRateRepository;
import com.serp.repository.MasterDataItemRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ExchangeRateService;
import com.serp.service.TcmbExchangeRateService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) + madde 144/2 - Döviz Kur Yönetimi.
 *
 * <p>Manuel kur girişi KALDIRILDI (madde 144/2): {@code exchange_rates} tablosuna kur yalnızca
 * {@link TcmbExchangeRateService} yazar. Bu controller kur SORGUSU + takip edilen para birimi
 * yönetimi (ekle / pasife al) + "şimdi senkronize et" uçlarını sunar.
 */
@RestController
@RequestMapping("/api/exchange-rates")
public class ExchangeRateController {

    private final ExchangeRateService exchangeRateService;
    private final ExchangeRateRepository exchangeRateRepository;
    private final TcmbExchangeRateService tcmbExchangeRateService;
    private final MasterDataItemRepository masterDataItemRepository;

    public ExchangeRateController(ExchangeRateService exchangeRateService,
            ExchangeRateRepository exchangeRateRepository,
            TcmbExchangeRateService tcmbExchangeRateService,
            MasterDataItemRepository masterDataItemRepository) {
        this.exchangeRateService = exchangeRateService;
        this.exchangeRateRepository = exchangeRateRepository;
        this.tcmbExchangeRateService = tcmbExchangeRateService;
        this.masterDataItemRepository = masterDataItemRepository;
    }

    @GetMapping("/rate")
    public BigDecimal rate(@RequestParam String currency, @RequestParam(required = false) LocalDate date) {
        Long companyId = CurrentUser.get().companyId();
        return exchangeRateService.sellingRateInTry(companyId, currency, date == null ? LocalDate.now() : date);
    }

    /** 4'lü kur seti (belirtilen tarih itibarıyla, forward-fill uygulanmış). */
    @GetMapping("/set")
    public Map<String, Object> rateSet(@RequestParam String currency, @RequestParam(required = false) LocalDate date) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate d = date == null ? LocalDate.now() : date;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("currency", currency.toUpperCase());
        m.put("date", d);
        m.put("selling", exchangeRateService.sellingRateInTry(companyId, currency, d));
        m.put("buying", exchangeRateService.buyingRateInTry(companyId, currency, d));
        m.put("effectiveBuying", exchangeRateService.effectiveBuyingInTry(companyId, currency, d));
        m.put("effectiveSelling", exchangeRateService.effectiveSellingInTry(companyId, currency, d));
        return m;
    }

    /** Kur geçmişi (son N gün) - salt-okunur. */
    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false, defaultValue = "60") int days) {
        return exchangeRateRepository
                .findByRateDateGreaterThanEqualOrderByRateDateDescCurrencyCodeAsc(LocalDate.now().minusDays(days))
                .stream().map(ExchangeRateController::view).toList();
    }

    // ─────────────────────── takip edilen para birimleri ───────────────────────

    /** Bu şirketin CURRENCY master kayıtları + her birinin en güncel kur seti (TRY hariç). */
    @GetMapping("/currencies")
    public List<Map<String, Object>> currencies() {
        Long companyId = CurrentUser.get().companyId();
        LocalDate today = LocalDate.now();
        java.util.Set<String> seen = new java.util.HashSet<>();
        return masterDataItemRepository
                .findByCompanyIdAndCategoryOrderByDisplayOrderAscNameAsc(companyId, "CURRENCY")
                .stream()
                // tarihsel mükerrer CURRENCY kayıtları (seed/import tekrarları) tek satıra indirilir;
                // aktif olan öncelikli tutulur (displayOrder sırasında aktifler zaten önce gelmez,
                // bu yüzden ilk görüleni al ama aktif bir kopya varsa onu tercih et)
                .filter(m -> m.getCode() != null)
                .sorted(java.util.Comparator.comparing((MasterDataItem m) -> Boolean.TRUE.equals(m.getIsActive()) ? 0 : 1)
                        .thenComparing(m -> m.getDisplayOrder() == null ? 0 : m.getDisplayOrder()))
                .filter(m -> seen.add(m.getCode().trim().toUpperCase()))
                .map(m -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    boolean isTry = "TRY".equalsIgnoreCase(m.getCode());
                    row.put("id", m.getId());
                    row.put("code", m.getCode());
                    row.put("name", m.getName());
                    row.put("symbol", m.getExtraText());
                    row.put("tracked", Boolean.TRUE.equals(m.getIsActive()));
                    row.put("systemCurrency", Boolean.TRUE.equals(m.getIsSystemCurrency()) || isTry);
                    if (!isTry && Boolean.TRUE.equals(m.getIsActive())) {
                        exchangeRateRepository.findLatestOnOrBefore(m.getCode().toUpperCase(), today).ifPresent(r -> {
                            row.put("rateDate", r.getRateDate());
                            row.put("forexSelling", r.getSellingRate());
                            row.put("forexBuying", r.getBuyingRate());
                            row.put("banknoteBuying", r.getEffectiveBuying());
                            row.put("banknoteSelling", r.getEffectiveSelling());
                        });
                    }
                    return row;
                })
                .toList();
    }

    /** Bir para birimini takibe al (is_active=true) ve son kurlarını hemen çek. */
    @PostMapping("/currencies/{code}/track")
    @Transactional
    public Map<String, Object> track(@PathVariable String code) {
        MasterDataItem item = currencyItem(code);
        item.setIsActive(true);
        item.setUpdatedAt(LocalDateTime.now());
        masterDataItemRepository.save(item);
        TcmbExchangeRateService.SyncResult sync = tcmbExchangeRateService.syncToday();
        return Map.of("code", item.getCode(), "tracked", true, "sync", sync.message());
    }

    /** Bir para birimini kullanımdan kaldır (soft-delete: is_active=false). TRY/sistem korunur. */
    @PostMapping("/currencies/{code}/untrack")
    @Transactional
    public Map<String, Object> untrack(@PathVariable String code) {
        MasterDataItem item = currencyItem(code);
        if (Boolean.TRUE.equals(item.getIsSystemCurrency()) || "TRY".equalsIgnoreCase(item.getCode())) {
            throw new BusinessRuleViolationException("Sistem para birimi (TRY) pasife alınamaz.");
        }
        item.setIsActive(false);
        item.setUpdatedAt(LocalDateTime.now());
        masterDataItemRepository.save(item);
        return Map.of("code", item.getCode(), "tracked", false,
                "message", "Bu para birimi pasife alındı. Yeni işlemlerde kullanılamayacak ancak geçmiş kayıtlarınız korundu.");
    }

    /** TCMB'den güncel kurları hemen çeker ("🔄 Kurları Şimdi Senkronize Et"). */
    @PostMapping("/sync")
    public TcmbExchangeRateService.SyncResult syncNow() {
        return tcmbExchangeRateService.syncToday();
    }

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm H - "Belirli Tarih İçin Çek":
     * geçmiş bir tarihe ait TCMB kuru eksikse/kontrol edilmek isteniyorsa admin bu uçtan
     * o tarihi elle senkronize edebilir (mevcut {@link TcmbExchangeRateService#syncForDate}
     * sarmalanır - yeni bir senkronizasyon MANTIĞI eklenmez). */
    @PostMapping("/sync/{date}")
    public TcmbExchangeRateService.SyncResult syncForDate(@PathVariable LocalDate date) {
        return tcmbExchangeRateService.syncForDate(date);
    }

    private MasterDataItem currencyItem(String code) {
        Long companyId = CurrentUser.get().companyId();
        return masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(companyId, "CURRENCY", code)
                .orElseThrow(() -> new BusinessRuleViolationException("Para birimi bulunamadı: " + code));
    }

    private static Map<String, Object> view(ExchangeRate r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("currencyCode", r.getCurrencyCode());
        m.put("rateDate", r.getRateDate());
        m.put("sellingRate", r.getSellingRate());
        m.put("buyingRate", r.getBuyingRate());
        m.put("effectiveBuying", r.getEffectiveBuying());
        m.put("effectiveSelling", r.getEffectiveSelling());
        return m;
    }
}
