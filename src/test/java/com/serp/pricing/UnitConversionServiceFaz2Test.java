package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.service.pricing.UnitConversionException;
import com.serp.service.pricing.UnitConversionService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * bkz. PROGRESS madde 126 FAZ 2 - Birim Dönüşüm Motoru (spec §4.2). Saf birim testi (DB/Spring
 * yok) - {@link UnitConversionService} durumsuz; {@link Product} bellek-içi kurulur.
 */
class UnitConversionServiceFaz2Test {

    private final UnitConversionService svc = new UnitConversionService();

    private Product product(String base, String secondary, String multiplier) {
        Product p = new Product();
        p.setStockCode("UC-TEST");
        p.setUnit(base);
        p.setSecondaryUnit(secondary);
        p.setSecondaryUnitMultiplier(multiplier == null ? null : new BigDecimal(multiplier));
        return p;
    }

    // ── toBaseQuantity ────────────────────────────────────────────────────────

    @Test
    void toBase_nullOrBaseUnit_isIdentity_caseInsensitive() {
        Product p = product("ADET", "KOLI", "12");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("50"), null)).isEqualByComparingTo("50");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("50"), "ADET")).isEqualByComparingTo("50");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("50"), "adet")).isEqualByComparingTo("50");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("50"), "  Adet  ")).isEqualByComparingTo("50");
    }

    @Test
    void toBase_secondaryUnit_multipliesByFactor() {
        Product p = product("ADET", "KOLI", "12");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("1"), "KOLI")).isEqualByComparingTo("12");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("100"), "KOLI")).isEqualByComparingTo("1200");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("2.5"), "KOLI")).isEqualByComparingTo("30");
    }

    @Test
    void toBase_specExample_1200AdetVs100KoliTier() {
        // spec §4.2: 1 Koli = 12 Adet; kural "100 Koli ve üzeri". Faturaya 1200 Adet girildi.
        Product p = product("ADET", "KOLI", "12");
        BigDecimal lineBase = svc.toBaseQuantity(p, new BigDecimal("1200"), "ADET"); // 1200
        BigDecimal tierBase = svc.toBaseQuantity(p, new BigDecimal("100"), "KOLI");  // 1200
        assertThat(lineBase).isEqualByComparingTo(tierBase);
        assertThat(lineBase.compareTo(tierBase) >= 0).isTrue(); // kural devreye girer
    }

    @Test
    void toBase_fractionalMultiplier() {
        // 1 YARIM_KOLI = 0.5 ADET
        Product p = product("ADET", "YARIM", "0.5");
        assertThat(svc.toBaseQuantity(p, new BigDecimal("10"), "YARIM")).isEqualByComparingTo("5");
    }

    @Test
    void toBase_unknownUnit_throws() {
        Product p = product("ADET", "KOLI", "12");
        assertThatThrownBy(() -> svc.toBaseQuantity(p, BigDecimal.ONE, "PALET"))
                .isInstanceOf(UnitConversionException.class)
                .hasMessageContaining("PALET");
    }

    @Test
    void toBase_noSecondaryDefined_nonBaseUnit_throws() {
        Product p = product("ADET", null, null);
        assertThatThrownBy(() -> svc.toBaseQuantity(p, BigDecimal.ONE, "KOLI"))
                .isInstanceOf(UnitConversionException.class);
        // multiplier tanımsız / sıfır ise de reddedilir
        Product p2 = product("ADET", "KOLI", "0");
        assertThatThrownBy(() -> svc.toBaseQuantity(p2, BigDecimal.ONE, "KOLI"))
                .isInstanceOf(UnitConversionException.class);
    }

    @Test
    void toBase_nullQuantity_isZero() {
        assertThat(svc.toBaseQuantity(product("ADET", "KOLI", "12"), null, "KOLI")).isEqualByComparingTo("0");
    }

    // ── fromBaseQuantity / convertQuantity ────────────────────────────────────

    @Test
    void fromBase_toSecondary_dividesByFactor() {
        Product p = product("ADET", "KOLI", "12");
        assertThat(svc.fromBaseQuantity(p, new BigDecimal("1200"), "KOLI")).isEqualByComparingTo("100");
        assertThat(svc.fromBaseQuantity(p, new BigDecimal("1200"), "ADET")).isEqualByComparingTo("1200");
        assertThat(svc.fromBaseQuantity(p, new BigDecimal("1200"), null)).isEqualByComparingTo("1200");
    }

    @Test
    void fromBase_nonTerminatingDivision_hasHighPrecision_noArithmeticException() {
        Product p = product("ADET", "KOLI", "3");
        BigDecimal r = svc.fromBaseQuantity(p, new BigDecimal("1000"), "KOLI"); // 333.333...
        assertThat(r).isGreaterThan(new BigDecimal("333.33333333"));
        assertThat(r).isLessThan(new BigDecimal("333.33333334"));
    }

    @Test
    void convertQuantity_secondaryToSecondary_viaBase() {
        // 1 KOLI = 12 ADET, ölçüm ADET; ama ürünün ikincili tek olduğundan KOLI->ADET->KOLI test
        Product p = product("ADET", "KOLI", "12");
        assertThat(svc.convertQuantity(p, new BigDecimal("5"), "KOLI", "ADET")).isEqualByComparingTo("60");
        assertThat(svc.convertQuantity(p, new BigDecimal("60"), "ADET", "KOLI")).isEqualByComparingTo("5");
    }

    // ── normalizeUnitPriceToBase ─────────────────────────────────────────────

    @Test
    void normalizePrice_perSecondaryUnit_toPerBaseUnit() {
        Product p = product("ADET", "KOLI", "12");
        // 880 TL / KOLİ  →  73.3333... TL / ADET
        BigDecimal perAdet = svc.normalizeUnitPriceToBase(p, new BigDecimal("880"), "KOLI");
        assertThat(perAdet).isGreaterThan(new BigDecimal("73.3333"));
        assertThat(perAdet).isLessThan(new BigDecimal("73.3334"));
        // base birim fiyatı değişmez
        assertThat(svc.normalizeUnitPriceToBase(p, new BigDecimal("73.33"), "ADET")).isEqualByComparingTo("73.33");
        assertThat(svc.normalizeUnitPriceToBase(p, new BigDecimal("73.33"), null)).isEqualByComparingTo("73.33");
    }

    @Test
    void normalizePrice_unknownUnit_throws() {
        Product p = product("ADET", "KOLI", "12");
        assertThatThrownBy(() -> svc.normalizeUnitPriceToBase(p, BigDecimal.TEN, "PALET"))
                .isInstanceOf(UnitConversionException.class);
    }
}
