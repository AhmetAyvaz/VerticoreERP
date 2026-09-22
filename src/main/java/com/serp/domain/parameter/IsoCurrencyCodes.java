package com.serp.domain.parameter;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * ISO 4217 para birimi kodları (yaygın kullanılanların bir alt kümesi) - "Muhasebe Hesap
 * Tanımları" araştırmasındaki bulgu: Para Birimleri Kurulum ekranında "ISO Kodu" serbest metin
 * kutusuydu, kullanıcı gerçek ISO kodunu bilmek zorundaydı. Bu, Birim Tanımlama'daki
 * {@code GibUnitCodes} ile AYNI desen: standart, kod-dışı bir referans liste - Para Birimi Ekle
 * formunda buradan seçilir, ad/sembol otomatik dolar (elle serbestçe değiştirilebilir).
 */
public final class IsoCurrencyCodes {

    public record Entry(String code, String name, String symbol) {}

    public static final List<Entry> ALL = List.of(
            new Entry("TRY", "Türk Lirası", "₺"),
            new Entry("USD", "ABD Doları", "$"),
            new Entry("EUR", "Euro", "€"),
            new Entry("GBP", "İngiliz Sterlini", "£"),
            new Entry("CHF", "İsviçre Frangı", "CHF"),
            new Entry("JPY", "Japon Yeni", "¥"),
            new Entry("CNY", "Çin Yuanı", "¥"),
            new Entry("CAD", "Kanada Doları", "CA$"),
            new Entry("AUD", "Avustralya Doları", "A$"),
            new Entry("SEK", "İsveç Kronu", "SEK"),
            new Entry("NOK", "Norveç Kronu", "NOK"),
            new Entry("DKK", "Danimarka Kronu", "DKK"),
            new Entry("RUB", "Rus Rublesi", "₽"),
            new Entry("AED", "BAE Dirhemi", "AED"),
            new Entry("SAR", "Suudi Arabistan Riyali", "SAR"),
            new Entry("QAR", "Katar Riyali", "QAR"),
            new Entry("KWD", "Kuveyt Dinarı", "KWD"),
            new Entry("EGP", "Mısır Lirası", "EGP"),
            new Entry("ILS", "İsrail Şekeli", "₪"),
            new Entry("IQD", "Irak Dinarı", "IQD"),
            new Entry("IRR", "İran Riyali", "IRR"),
            new Entry("AZN", "Azerbaycan Manatı", "AZN"),
            new Entry("GEL", "Gürcistan Larisi", "GEL"),
            new Entry("UAH", "Ukrayna Grivnası", "UAH"),
            new Entry("PLN", "Polonya Zlotisi", "PLN"),
            new Entry("CZK", "Çek Korunası", "CZK"),
            new Entry("HUF", "Macar Forinti", "HUF"),
            new Entry("RON", "Rumen Leyi", "RON"),
            new Entry("BGN", "Bulgar Levası", "BGN"),
            new Entry("HRK", "Hırvat Kunası", "HRK"),
            new Entry("RSD", "Sırp Dinarı", "RSD"),
            new Entry("ALL", "Arnavut Leki", "ALL"),
            new Entry("MKD", "Kuzey Makedonya Dinarı", "MKD"),
            new Entry("BAM", "Bosna Hersek Markı", "BAM"),
            new Entry("INR", "Hindistan Rupisi", "₹"),
            new Entry("PKR", "Pakistan Rupisi", "PKR"),
            new Entry("KRW", "Güney Kore Wonu", "₩"),
            new Entry("SGD", "Singapur Doları", "S$"),
            new Entry("HKD", "Hong Kong Doları", "HK$"),
            new Entry("MYR", "Malezya Ringgiti", "MYR"),
            new Entry("THB", "Tayland Bahtı", "฿"),
            new Entry("IDR", "Endonezya Rupiahı", "IDR"),
            new Entry("ZAR", "Güney Afrika Randı", "ZAR"),
            new Entry("NGN", "Nijerya Nairası", "NGN"),
            new Entry("BRL", "Brezilya Reali", "R$"),
            new Entry("MXN", "Meksika Pesosu", "MX$"),
            new Entry("KZT", "Kazakistan Tengesi", "KZT"),
            new Entry("TMT", "Türkmenistan Manatı", "TMT"),
            new Entry("XDR", "Özel Çekme Hakkı (IMF)", "XDR"));

    private static final Map<String, Entry> BY_CODE =
            ALL.stream().collect(Collectors.toUnmodifiableMap(Entry::code, Function.identity()));

    private IsoCurrencyCodes() {}

    public static Entry get(String code) {
        return code == null ? null : BY_CODE.get(code.trim().toUpperCase());
    }
}
