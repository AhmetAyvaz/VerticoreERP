package com.serp.domain.inventory;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * GİB e-Fatura/e-İrsaliye'nin kabul ettiği UN/ECE Rec 20 birim kodları (yaygın kullanılan alt küme).
 * Bu bir STANDART referans listesidir (kullanıcı verisi değil): Birim Tanımlama'da "GİB Birim Kodu"
 * seçimi buradan yapılır, e-Fatura XML'ine seçilen kod doğrudan yazılır.
 * {@code symbol} yalnızca önerilen görünüm sembolüdür (kullanıcı değiştirebilir).
 */
public final class GibUnitCodes {

    public record Entry(String code, String name, String symbol) {}

    public static final List<Entry> ALL = List.of(
            new Entry("C62", "Adet", "ad."),
            new Entry("CT", "Koli", "koli"),
            new Entry("BX", "Kutu", "kutu"),
            new Entry("PA", "Paket", "pk."),
            new Entry("PK", "Ambalaj", "amb."),
            new Entry("PF", "Palet", "palet"),
            new Entry("BG", "Torba", "torba"),
            new Entry("BO", "Şişe", "şişe"),
            new Entry("CA", "Teneke", "tnk."),
            new Entry("CS", "Kasa", "kasa"),
            new Entry("BE", "Balya", "balya"),
            new Entry("RO", "Rulo", "rulo"),
            new Entry("AA", "Top", "top"),
            new Entry("SET", "Set / Takım", "set"),
            new Entry("PR", "Çift", "çift"),
            new Entry("DZN", "Düzine", "dz."),
            new Entry("KGM", "Kilogram", "kg"),
            new Entry("GRM", "Gram", "g"),
            new Entry("MGM", "Miligram", "mg"),
            new Entry("TNE", "Ton", "t"),
            new Entry("LBR", "Libre", "lb"),
            new Entry("ONZ", "Ons", "oz"),
            new Entry("LTR", "Litre", "lt"),
            new Entry("MLT", "Mililitre", "ml"),
            new Entry("GLL", "Galon", "gal"),
            new Entry("MTR", "Metre", "m"),
            new Entry("CMT", "Santimetre", "cm"),
            new Entry("MMT", "Milimetre", "mm"),
            new Entry("DMT", "Desimetre", "dm"),
            new Entry("KTM", "Kilometre", "km"),
            new Entry("INH", "İnç", "in"),
            new Entry("FOT", "Fit", "ft"),
            new Entry("YRD", "Yarda", "yd"),
            new Entry("MTK", "Metrekare", "m²"),
            new Entry("CMK", "Santimetrekare", "cm²"),
            new Entry("MTQ", "Metreküp", "m³"),
            new Entry("CMQ", "Santimetreküp", "cm³"),
            new Entry("HUR", "Saat", "sa"),
            new Entry("MIN", "Dakika", "dk"),
            new Entry("SEC", "Saniye", "sn"),
            new Entry("DAY", "Gün", "gün"),
            new Entry("WEE", "Hafta", "hf."),
            new Entry("MON", "Ay", "ay"),
            new Entry("ANN", "Yıl", "yıl"),
            new Entry("KWH", "Kilowatt Saat", "kWh"),
            new Entry("MWH", "Megawatt Saat", "MWh"),
            new Entry("KWT", "Kilowatt", "kW"));

    private static final Map<String, Entry> BY_CODE =
            ALL.stream().collect(Collectors.toUnmodifiableMap(Entry::code, Function.identity()));

    private GibUnitCodes() {}

    public static boolean contains(String code) {
        return code != null && BY_CODE.containsKey(code.trim().toUpperCase());
    }

    public static Entry get(String code) {
        return code == null ? null : BY_CODE.get(code.trim().toUpperCase());
    }
}
