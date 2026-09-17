package com.serp.engine;

import java.math.BigDecimal;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - bir belgenin (fatura) KALEM-BAZLI (henüz
 * GRUPLANMAMIŞ - {@link VatBreakdownLine}'ın aksine) ürün/kategori + KDV oranı bilgisiyle
 * taşınan matrah/KDV/maliyet tutarı. {@link PostingContext#getProductAccountBreakdown()} ile
 * taşınır; {@link ProductAccountRouter} bu kalemleri gezip HER biri için hedef hesabı (ürün
 * override → kategori override → KDV-oranı formülü) çözüp HEDEF HESABA GÖRE birleştirir -
 * gruplama burada değil, router'ın merge adımında olur.
 *
 * @param productId      kalemin ürün id'si (null olabilir - serbest metin kalemi vb.)
 * @param categoryId     ürünün doğrudan kategori id'si (null olabilir)
 * @param vatRatePercent KDV oranı yüzde olarak - override yoksa {@link VatRateAccountRouter}'ın
 *                       formülüne/override'ına düşmek için kullanılır
 * @param netAmount      bu kalemin matrahı
 * @param vatAmount      bu kalemin hesaplanan KDV'si
 * @param costAmount     bu kalemin stok maliyeti (yalnızca COGS/stok akışlarında kullanılır)
 */
public record ProductAccountBreakdownLine(
        Long productId, Long categoryId, BigDecimal vatRatePercent,
        BigDecimal netAmount, BigDecimal vatAmount, BigDecimal costAmount) {
}
