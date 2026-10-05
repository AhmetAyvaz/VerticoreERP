package com.serp.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.storefront.Storefront;
import com.serp.service.StoreCartService.Cart;
import com.serp.service.StoreCartService.Line;
import com.serp.service.StoreCheckoutService.Address;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S6a. Kargo ve kapıda ödeme ücreti, SUNUCUDA kurum kurallarından hesaplanır (istemci ücret göndermez):
 * <ol>
 * <li>Gel-al: ücret yok.</li>
 * <li>Kargo: KDV dahil sepet tutarı "ücretsiz kargo eşiği"ne ulaştıysa 0; değilse sepet desisi (satır miktarı × ürün desisi) için, ilin (yoksa "tüm iller") ücret
 * basamaklarından desiyi karşılayan en küçük basamağın ücreti. Basamak tanımlı değilse kargo ücretsizdir; tanımlı ama desiyi karşılayan yoksa gönderim reddedilir.</li>
 * <li>Kapıda ödeme: üst tutar sınırı aşılırsa reddedilir; ek ücret eklenir.</li>
 * </ol>
 * Tüm ücretler KDV dahil tutardır; toplamlar BigDecimal, 2 basamak HALF_UP.
 */
@Service
public class StoreShippingService {

    /** Ücret basamağı: {@code city} boş = tüm iller; {@code maxDesi} bu basamağın üst sınırı (dahil). */
    public record Rate(String city, BigDecimal maxDesi, BigDecimal fee) {}

    public record Fees(BigDecimal shipping, BigDecimal cod, BigDecimal desi) {
        public BigDecimal total() {
            return shipping.add(cod);
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_RATES = 200;

    private final JdbcTemplate jdbc;

    public StoreShippingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Fees quote(Storefront sf, Cart cart, String delivery, Address ship, String paymentMethod) {
        BigDecimal desi = BigDecimal.ZERO;
        BigDecimal shipping = BigDecimal.ZERO;
        if ("SHIPMENT".equals(delivery)) {
            desi = desi(cart);
            BigDecimal threshold = sf.getFreeShippingThreshold();
            boolean free = threshold != null && cart.gross().compareTo(threshold) >= 0;
            List<Rate> rates = rates(sf.getShippingRatesJson());
            if (!free && !rates.isEmpty()) {
                shipping = rateFor(rates, ship == null ? null : ship.city(), desi);
            }
        }
        BigDecimal cod = BigDecimal.ZERO;
        if ("COD".equals(paymentMethod)) {
            if (sf.getCodMaxAmount() != null && cart.gross().add(shipping).compareTo(sf.getCodMaxAmount()) > 0) {
                throw new BusinessRuleViolationException("Kapıda ödeme en fazla " + sf.getCodMaxAmount().stripTrailingZeros().toPlainString() + " TL'lik siparişlerde kullanılabilir.");
            }
            cod = sf.getCodFee();
        }
        return new Fees(shipping, cod, desi);
    }

    private BigDecimal desi(Cart cart) {
        BigDecimal total = BigDecimal.ZERO;
        for (Line l : cart.lines()) {
            List<BigDecimal> found = jdbc.queryForList("SELECT desi FROM products WHERE id = ?", BigDecimal.class, l.productId());
            BigDecimal d = found.isEmpty() ? null : found.get(0); // desi boş olabilir (null) - 0 sayılır
            total = total.add(d == null ? BigDecimal.ZERO : d.multiply(l.quantity()));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal rateFor(List<Rate> rates, String city, BigDecimal desi) {
        String key = fold(city);
        List<Rate> cityRates = rates.stream().filter(r -> !fold(r.city()).isEmpty() && fold(r.city()).equals(key)).toList();
        List<Rate> pool = cityRates.isEmpty() ? rates.stream().filter(r -> fold(r.city()).isEmpty()).toList() : cityRates;
        return pool.stream().filter(r -> r.maxDesi().compareTo(desi) >= 0).min(Comparator.comparing(Rate::maxDesi)).map(Rate::fee)
                .orElseThrow(() -> new BusinessRuleViolationException("Bu adrese bu ağırlıkta gönderim yapılamıyor; lütfen mağaza ile iletişime geçin."));
    }

    /** İl karşılaştırması: büyük/küçük harf ve Türkçe karakter farkı gözetilmez (İstanbul = istanbul). */
    public static String fold(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s.trim().replace('ı', 'i').replace('İ', 'i'), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    // ───────────────────────────── vitrin ayarı (JSON) ─────────────────────────────

    public static List<Rate> rates(String json) {
        try {
            return json == null || json.isBlank() ? List.of() : JSON.readValue(json, new TypeReference<List<Rate>>() {});
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Kargo ücret tablosu okunamadı.");
        }
    }

    /** Ücret tablosunu doğrular ve kaydedilecek JSON'u üretir (boş liste = null). */
    public static String validatedJson(List<Rate> rates) {
        if (rates == null || rates.isEmpty()) {
            return null;
        }
        if (rates.size() > MAX_RATES) {
            throw new BusinessRuleViolationException("En fazla " + MAX_RATES + " kargo ücret basamağı tanımlanabilir.");
        }
        List<Rate> clean = new ArrayList<>();
        for (Rate r : rates) {
            if (r.maxDesi() == null || r.maxDesi().signum() <= 0 || r.fee() == null || r.fee().signum() < 0) {
                throw new BusinessRuleViolationException("Her kargo basamağı için desi üst sınırı (0'dan büyük) ve ücret (negatif olmayan) zorunludur.");
            }
            String city = r.city() == null || r.city().isBlank() ? null : r.city().trim();
            if (city != null && city.length() > 100) {
                throw new BusinessRuleViolationException("İl adı en fazla 100 karakter olabilir.");
            }
            clean.add(new Rate(city, r.maxDesi().setScale(2, RoundingMode.HALF_UP), r.fee().setScale(2, RoundingMode.HALF_UP)));
        }
        long distinct = clean.stream().map(r -> fold(r.city()) + "|" + r.maxDesi()).collect(Collectors.toSet()).size();
        if (distinct != clean.size()) {
            throw new BusinessRuleViolationException("Aynı il ve desi sınırı için birden fazla basamak tanımlanamaz.");
        }
        try {
            return JSON.writeValueAsString(clean);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Kargo ücret tablosu kaydedilemedi.");
        }
    }
}
