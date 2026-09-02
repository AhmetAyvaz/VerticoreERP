package com.serp.service.pricing;

import com.serp.domain.inventory.Product;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 126 - Pricing & Contract Engine, spec §4.2 (Birim Dönüşümü ve Miktar Kademesi).
 *
 * <p><b>MİMARİ UYARLAMA:</b> Bu ERP'de GLOBAL bir {@code units} tablosu YOKTUR. Birim dönüşümü
 * ürün-bazlıdır: her ürün kartında {@code unit} (Ana/Temel Birim), {@code secondaryUnit} ve
 * {@code secondaryUnitMultiplier} vardır ({@code 1 secondaryUnit = multiplier × baseUnit}).
 * Pricing Engine, miktar kademesi (tier) kontrolü yapmadan önce ekrandaki miktarı DAİMA
 * Temel Birime çevirir; fiyat listesi satırı farklı bir birimde fiyatlanmışsa (örn. KOLİ),
 * o birim fiyatı da Temel Birim başına normalize edilir.
 *
 * <p>spec örneği: 1 Koli = 12 Adet, kural "100 Koli ve üzeri %10". Faturaya "1.200 Adet"
 * girildiğinde: {@code toBaseQuantity} zaten Adet döndürür; kural miktarı da (Koli cinsinden
 * 100) {@code toBaseQuantity(100, "KOLI") = 1200} olarak Temel Birime çevrilir; 1200 >= 1200
 * → kural uygulanır.
 */
@Service
public class UnitConversionService {

    /** Yüksek hassasiyet - bölme (base→secondary) irrasyonel sonuç verebilir. */
    private static final MathContext MC = new MathContext(20, RoundingMode.HALF_UP);

    /**
     * Verilen miktarı ({@code fromUnit} biriminde) ürünün TEMEL BİRİMİNE çevirir.
     *
     * @param fromUnit null veya ürünün ana birimi → miktar değişmez; ürünün ikincil birimi →
     *                 {@code qty × secondaryUnitMultiplier}; başka bir değer → {@link UnitConversionException}.
     */
    public BigDecimal toBaseQuantity(Product product, BigDecimal qty, String fromUnit) {
        if (qty == null) {
            return BigDecimal.ZERO;
        }
        String base = norm(product.getUnit());
        String from = norm(fromUnit);
        if (from == null || from.equals(base)) {
            return qty;
        }
        String secondary = norm(product.getSecondaryUnit());
        BigDecimal multiplier = product.getSecondaryUnitMultiplier();
        if (secondary != null && secondary.equals(from) && isPositive(multiplier)) {
            return qty.multiply(multiplier);
        }
        throw new UnitConversionException(
                "Birim dönüşümü çözülemedi: ürün '" + product.getStockCode() + "' için '" + fromUnit
                        + "' birimi tanımlı değil (ana: " + product.getUnit() + ", ikincil: " + product.getSecondaryUnit() + ").");
    }

    /**
     * Ürünün TEMEL BİRİMİNDEKİ bir miktarı {@code toUnit} birimine çevirir (base→secondary =
     * {@code qty ÷ multiplier}).
     */
    public BigDecimal fromBaseQuantity(Product product, BigDecimal baseQty, String toUnit) {
        if (baseQty == null) {
            return BigDecimal.ZERO;
        }
        String base = norm(product.getUnit());
        String to = norm(toUnit);
        if (to == null || to.equals(base)) {
            return baseQty;
        }
        String secondary = norm(product.getSecondaryUnit());
        BigDecimal multiplier = product.getSecondaryUnitMultiplier();
        if (secondary != null && secondary.equals(to) && isPositive(multiplier)) {
            return baseQty.divide(multiplier, MC);
        }
        throw new UnitConversionException(
                "Birim dönüşümü çözülemedi: ürün '" + product.getStockCode() + "' için '" + toUnit + "' birimi tanımlı değil.");
    }

    /** {@code fromUnit} → {@code toUnit} (Temel Birim üzerinden köprü). */
    public BigDecimal convertQuantity(Product product, BigDecimal qty, String fromUnit, String toUnit) {
        return fromBaseQuantity(product, toBaseQuantity(product, qty, fromUnit), toUnit);
    }

    /**
     * {@code priceInUnit} = 1 {@code priceUnit} için fiyat. Bunu 1 TEMEL BİRİM için fiyata
     * normalize eder (örn. 880 TL/KOLİ, 1 KOLİ = 12 ADET → 73,3333 TL/ADET).
     */
    public BigDecimal normalizeUnitPriceToBase(Product product, BigDecimal priceInUnit, String priceUnit) {
        if (priceInUnit == null) {
            return BigDecimal.ZERO;
        }
        String base = norm(product.getUnit());
        String pu = norm(priceUnit);
        if (pu == null || pu.equals(base)) {
            return priceInUnit;
        }
        String secondary = norm(product.getSecondaryUnit());
        BigDecimal multiplier = product.getSecondaryUnitMultiplier();
        if (secondary != null && secondary.equals(pu) && isPositive(multiplier)) {
            return priceInUnit.divide(multiplier, MC);
        }
        throw new UnitConversionException(
                "Fiyat birimi çözülemedi: ürün '" + product.getStockCode() + "' için '" + priceUnit + "'.");
    }

    private static String norm(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t.toUpperCase();
    }

    private static boolean isPositive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }
}
