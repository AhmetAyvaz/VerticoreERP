package com.serp.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Kalem/dip toplam hesaplarini tek yerden yapan yardimci sinif (bkz. SS1.3, SS2.3 "Kalemler, Dip Toplamlar"). */
public final class PricingCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private PricingCalculator() {}

    public record LineTotals(BigDecimal net, BigDecimal vat, BigDecimal grand) {}

    public static LineTotals computeLine(
            BigDecimal quantity, BigDecimal unitPrice, BigDecimal discount1, BigDecimal discount2, BigDecimal vatRate) {
        return computeLine(quantity, unitPrice, discount1, discount2, null, vatRate);
    }

    /**
     * bkz. PROGRESS.md madde 39 (V18) - discountAmount (TL), yuzde indirimlerinden (discount1/discount2)
     * SONRA, KDV hesabindan ONCE dusulen sabit tutarli bir indirim asamasidir (frontend '%'/'TL'
     * toggle'i ile bu ikisi ayni satirda birlikte DEGIL, birbirinin YERINE kullanilir - ama hesap
     * motoru ikisini de guvenle uygulayabilir, karisikliga izin vermez). Net, sifirin altina
     * dusemez (asiri TL indirimi negatif fatura uretmez).
     */
    public static LineTotals computeLine(
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discount1,
            BigDecimal discount2,
            BigDecimal discountAmount,
            BigDecimal vatRate) {
        return computeLine(quantity, unitPrice, discount1, discount2, discountAmount, vatRate, BigDecimal.ONE);
    }

    /**
     * bkz. GÖREV bölüm 4 (madde 46) - İkincil Birim Çarpanı. `unitPrice` HER ZAMAN Ana Birim
     * (en küçük birim) fiyatı olarak yorumlanır; İkincil Birim (orn. KOLİ) seçilince
     * `unitMultiplier` (orn. 12) satır brüt tutarına da uygulanır - "Miktar × Birim Fiyat ×
     * Çarpan" (PRD'nin bire bir istediği formül). Ana Birim seçiliyken `unitMultiplier=1`
     * olduğundan formül eski davranışla TAM GERİYE UYUMLUDUR.
     */
    public static LineTotals computeLine(
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discount1,
            BigDecimal discount2,
            BigDecimal discountAmount,
            BigDecimal vatRate,
            BigDecimal unitMultiplier) {
        return computeLine(quantity, unitPrice, discount1, discount2, null, null, discountAmount, vatRate, unitMultiplier);
    }

    /**
     * bkz. PROGRESS madde 135 ([TC-FIYAT-001]) - 3+ kademeli bileşik iskonto (%10+5+2+1 gibi);
     * her kademe önceki net üzerinden ardışık uygulanır, sonra TL sabit iskonto.
     */
    public static LineTotals computeLine(
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discount1,
            BigDecimal discount2,
            BigDecimal discount3,
            BigDecimal discount4,
            BigDecimal discountAmount,
            BigDecimal vatRate,
            BigDecimal unitMultiplier) {
        BigDecimal gross = quantity.multiply(unitPrice).multiply(nz1(unitMultiplier));
        BigDecimal afterChain = applyDiscount(applyDiscount(applyDiscount(applyDiscount(gross, discount1), discount2), discount3), discount4);
        BigDecimal net = afterChain.subtract(nz(discountAmount)).setScale(2, RoundingMode.HALF_UP);
        if (net.signum() < 0) {
            net = BigDecimal.ZERO;
        }
        BigDecimal vat = net.multiply(nz(vatRate)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return new LineTotals(net, vat, net.add(vat));
    }

    private static BigDecimal applyDiscount(BigDecimal amount, BigDecimal discountPercent) {
        if (discountPercent == null || discountPercent.signum() == 0) {
            return amount;
        }
        return amount.multiply(HUNDRED.subtract(discountPercent)).divide(HUNDRED, 6, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal nz1(BigDecimal value) {
        return value == null ? BigDecimal.ONE : value;
    }
}
