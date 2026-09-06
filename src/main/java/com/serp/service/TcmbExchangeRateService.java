package com.serp.service;

import com.serp.domain.report.ExchangeRate;
import com.serp.repository.ExchangeRateRepository;
import com.serp.repository.MasterDataItemRepository;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * bkz. PROGRESS madde 144/2 - TCMB Döviz Kuru Otomasyon Servisi. Manuel kur girişi KALDIRILDI;
 * {@code exchange_rates} tablosuna kur YALNIZCA buradan yazılır.
 *
 * <p>Kaynak: TCMB günlük kur bülteni XML'i ({@code today.xml} veya tarihli
 * {@code /kurlar/{yyyyMM}/{ddMMyyyy}.xml}). Yalnızca {@code master_data_items}'ta CURRENCY
 * kategorisinde AKTİF (is_active=true, TRY hariç) para birimlerinin kurları çekilip kaydedilir.
 *
 * <p>Fallback: belge (Sipariş/Fatura/İrsaliye) oluştururken kur sorgusu {@link ExchangeRateService}
 * üzerinden {@code findLatestOnOrBefore} ile yapılır - o günün kuru henüz çekilmemişse (hafta sonu,
 * tatil, 15:30 öncesi) en son geçerli kur kullanılır, işlem ASLA kilitlenmez.
 */
@Service
public class TcmbExchangeRateService {

    private static final Logger log = LoggerFactory.getLogger(TcmbExchangeRateService.class);

    private static final String TODAY_URL = "https://www.tcmb.gov.tr/kurlar/today.xml";
    private static final String DATED_URL = "https://www.tcmb.gov.tr/kurlar/%s/%s.xml";
    private static final DateTimeFormatter YYYYMM = DateTimeFormatter.ofPattern("yyyyMM");
    private static final DateTimeFormatter DDMMYYYY = DateTimeFormatter.ofPattern("ddMMyyyy");
    private static final DateTimeFormatter TARIH_ATTR = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final ExchangeRateRepository exchangeRateRepository;
    private final MasterDataItemRepository masterDataItemRepository;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public TcmbExchangeRateService(ExchangeRateRepository exchangeRateRepository,
            MasterDataItemRepository masterDataItemRepository) {
        this.exchangeRateRepository = exchangeRateRepository;
        this.masterDataItemRepository = masterDataItemRepository;
    }

    public record SyncResult(LocalDate rateDate, int upserted, List<String> currencies, String message) {}

    /** Bugünün (TCMB'nin en güncel) bültenini çeker. Scheduler + "Şimdi Senkronize Et" bunu çağırır. */
    @Transactional
    public SyncResult syncToday() {
        return syncFromUrl(TODAY_URL);
    }

    /** Belirli bir tarihin bültenini çeker (geriye dönük doldurma / eksik gün tamamlama). */
    @Transactional
    public SyncResult syncForDate(LocalDate date) {
        return syncFromUrl(DATED_URL.formatted(date.format(YYYYMM), date.format(DDMMYYYY)));
    }

    private SyncResult syncFromUrl(String url) {
        Set<String> tracked = new LinkedHashSet<>(masterDataItemRepository.findActiveCurrencyCodes());
        if (tracked.isEmpty()) {
            return new SyncResult(null, 0, List.of(), "Takip edilen (aktif) para birimi yok.");
        }
        String xml;
        try {
            xml = fetch(url);
        } catch (RuntimeException e) {
            log.warn("TCMB kur bülteni çekilemedi ({}): {}", url, e.getMessage());
            return new SyncResult(null, 0, List.of(), "TCMB'ye ulaşılamadı: " + e.getMessage());
        }
        return parseAndUpsert(xml, tracked);
    }

    /** Test edilebilirlik için ayrılmış: verilen XML gövdesini parse edip aktif para birimlerini kaydeder. */
    @Transactional
    public SyncResult parseAndUpsert(String xml, Set<String> trackedUpperCodes) {
        Document doc;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setExpandEntityReferences(false);
            doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            log.warn("TCMB XML ayrıştırılamadı: {}", e.getMessage());
            return new SyncResult(null, 0, List.of(), "XML ayrıştırılamadı.");
        }

        LocalDate rateDate = extractDate(doc);
        NodeList currencies = doc.getElementsByTagName("Currency");
        int upserted = 0;
        List<String> done = new ArrayList<>();
        for (int i = 0; i < currencies.getLength(); i++) {
            Element c = (Element) currencies.item(i);
            String raw = attr(c, "Kod");
            if (raw == null) {
                raw = text(c, "CurrencyCode");
            }
            if (raw == null) {
                continue;
            }
            final String code = raw.trim().toUpperCase();
            if (!trackedUpperCodes.contains(code)) {
                continue;
            }
            BigDecimal unit = parse(text(c, "Unit"));
            if (unit == null || unit.signum() <= 0) {
                unit = BigDecimal.ONE;
            }
            BigDecimal forexSelling = perUnit(text(c, "ForexSelling"), unit);
            BigDecimal forexBuying = perUnit(text(c, "ForexBuying"), unit);
            BigDecimal banknoteBuying = perUnit(text(c, "BanknoteBuying"), unit);
            BigDecimal banknoteSelling = perUnit(text(c, "BanknoteSelling"), unit);

            // en az bir "satış" kuru olmalı (bazı egzotik kodlarda yalnızca efektif var)
            BigDecimal selling = forexSelling != null ? forexSelling : banknoteSelling;
            if (selling == null || selling.signum() <= 0) {
                continue;
            }

            ExchangeRate r = exchangeRateRepository.findByCurrencyCodeAndRateDate(code, rateDate)
                    .orElseGet(() -> {
                        ExchangeRate n = new ExchangeRate();
                        n.setCurrencyCode(code);
                        n.setRateDate(rateDate);
                        n.setCreatedAt(LocalDateTime.now());
                        return n;
                    });
            r.setSellingRate(selling);
            r.setBuyingRate(forexBuying);
            r.setEffectiveBuying(banknoteBuying);
            r.setEffectiveSelling(banknoteSelling);
            exchangeRateRepository.save(r);
            upserted++;
            done.add(code);
        }
        String msg = upserted > 0
                ? rateDate + " tarihli TCMB kurları güncellendi (" + upserted + " para birimi)."
                : "Güncellenecek kur bulunamadı.";
        log.info("TCMB kur senkronizasyonu: {}", msg);
        return new SyncResult(rateDate, upserted, done, msg);
    }

    // ─────────────────────────────── yardımcılar ───────────────────────────────

    private String fetch(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "SERP-ERP/1.0 (exchange-rate-sync)")
                    .GET()
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + res.statusCode());
            }
            return res.body();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e.getClass().getSimpleName() + ": " + e.getMessage(), e);
        }
    }

    private static LocalDate extractDate(Document doc) {
        Element root = doc.getDocumentElement();
        String tarih = root == null ? null : root.getAttribute("Tarih");
        if (tarih != null && !tarih.isBlank()) {
            try {
                return LocalDate.parse(tarih.trim(), TARIH_ATTR);
            } catch (RuntimeException ignored) {
                // düş
            }
        }
        return LocalDate.now();
    }

    private static String attr(Element e, String name) {
        String v = e.getAttribute(name);
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String text(Element parent, String tag) {
        NodeList nl = parent.getElementsByTagName(tag);
        if (nl.getLength() == 0 || nl.item(0).getTextContent() == null) {
            return null;
        }
        String t = nl.item(0).getTextContent().trim();
        return t.isEmpty() ? null : t;
    }

    private static BigDecimal parse(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(s.trim().replace(",", "."));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal perUnit(String raw, BigDecimal unit) {
        BigDecimal v = parse(raw);
        if (v == null) {
            return null;
        }
        return unit.compareTo(BigDecimal.ONE) == 0 ? v : v.divide(unit, new MathContext(12));
    }
}
