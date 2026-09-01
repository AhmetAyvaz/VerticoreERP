package com.serp.service.excel;

/**
 * bkz. PROGRESS madde 120 bölüm 3 - generic Excel Import/Export altyapısı: bir varlık şablonunun
 * tek bir kolonu. {@code header} Excel'de görünen başlık, {@code field} descriptor'ın satır
 * map'inde kullandığı anahtar (çoğunlukla header ile aynı), {@code required} şablonda {@code *}
 * ile işaretlenir ve boşsa import'ta RowError üretir.
 */
public record ExcelColumn(String header, boolean required) {
    public static ExcelColumn req(String header) {
        return new ExcelColumn(header, true);
    }

    public static ExcelColumn opt(String header) {
        return new ExcelColumn(header, false);
    }
}
