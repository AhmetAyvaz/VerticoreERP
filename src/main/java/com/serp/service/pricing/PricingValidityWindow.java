package com.serp.service.pricing;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * bkz. PROGRESS madde 131 (test.md CODE-09) - fiyat listesi / cari sözleşme geçerlilik
 * penceresi için TEK, GÜN-BAZLI semantik. Önceden {@code PricingEngine.activeAgreements}
 * ({@code atStartOfDay() + plusDays(1).minusNanos(1)}), {@code PriceListService.effectiveStatus}
 * ({@code isBefore(now)} - an bazlı) ve {@code CommercialAgreementService.datesOverlap} (düz
 * karşılaştırma) farklı davranıyordu; aynı gün sınırında sonuç öngörülemezdi.
 *
 * <p>Kural: pencere GÜN çözünürlüğünde ve HER İKİ UÇ DAHİL. "31.12.2026'ya kadar geçerli" bir
 * sözleşme, 31.12.2026 günü boyunca (23:59 dahil) aktiftir.
 *
 * <p>bkz. PROGRESS madde 158 F5 (spec §3 S7) - {@code valid_from}/{@code valid_to} sütunları artık
 * {@code TIMESTAMPTZ} (V161). "Bugün" tarihli belgeler için {@link #isActiveAtInstant} ile GERÇEK
 * zaman-damgalı (an) kıyas yapılır - gece yarısı sınırında bir fiyat listesinin fazladan 24 saat
 * geçerli görünmesi (gün-bazlı üst sınır) engellenir. Geçmiş/gelecek tarihli belgelerde alt-gün
 * hassasiyeti anlamsız olduğundan {@link #isActiveOn} (gün-bazlı) kullanılmaya devam eder.
 */
public final class PricingValidityWindow {

    private PricingValidityWindow() {}

    /**
     * bkz. madde 158 F5 - {@code at} anında (gerçek zaman damgası, gün'e yuvarlanmadan) pencere
     * aktif mi. {@code validFrom} null ise "her zaman başlamış", {@code validTo} null ise
     * "süresiz". Karşılaştırma zaman dilimi tutarlıdır (kolonlar TIMESTAMPTZ, JDBC her iki yönde
     * aynı zonu uygular).
     */
    public static boolean isActiveAtInstant(LocalDateTime validFrom, LocalDateTime validTo, LocalDateTime at) {
        LocalDateTime t = at == null ? LocalDateTime.now() : at;
        if (validFrom != null && validFrom.isAfter(t)) {
            return false;
        }
        return validTo == null || !validTo.isBefore(t);
    }

    /** {@code docDate} penceredeyse true. {@code validFrom} null ise "her zaman başlamış",
     * {@code validTo} null ise "süresiz" sayılır. */
    public static boolean isActiveOn(LocalDateTime validFrom, LocalDateTime validTo, LocalDate docDate) {
        LocalDate d = docDate == null ? LocalDate.now() : docDate;
        if (validFrom != null && validFrom.toLocalDate().isAfter(d)) {
            return false;
        }
        return validTo == null || !validTo.toLocalDate().isBefore(d);
    }

    /** İki [from,to] penceresi GÜN bazında kesişiyor mu (her iki uç dahil). null uçlar açık kabul edilir. */
    public static boolean overlaps(
            LocalDateTime aFrom, LocalDateTime aTo, LocalDateTime bFrom, LocalDateTime bTo) {
        LocalDate af = aFrom == null ? LocalDate.MIN : aFrom.toLocalDate();
        LocalDate at = aTo == null ? LocalDate.MAX : aTo.toLocalDate();
        LocalDate bf = bFrom == null ? LocalDate.MIN : bFrom.toLocalDate();
        LocalDate bt = bTo == null ? LocalDate.MAX : bTo.toLocalDate();
        return !af.isAfter(bt) && !bf.isAfter(at);
    }

    /** {@code validTo} geçmiş bir güne düşüyor mu (bugün henüz o günün İÇİNDEYSE süresi geçmemiştir). */
    public static boolean isExpiredAsOf(LocalDateTime validTo, LocalDate today) {
        return validTo != null && validTo.toLocalDate().isBefore(today == null ? LocalDate.now() : today);
    }
}
