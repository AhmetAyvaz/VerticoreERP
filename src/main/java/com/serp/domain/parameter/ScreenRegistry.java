package com.serp.domain.parameter;

import java.util.List;
import java.util.Optional;

/**
 * bkz. serp-spec.md SS4.1 (Ekran-Alan Esleme Tablosu) + SS4.1/C ek karari
 * (Liste ekranlari: field_scope=LIST_COLUMN). field_definitions.screen_key
 * icin gecerli sabit degerler burada tek yerde tutulur - hem GET
 * ?module=... filtresini (bir modulun tum ekranlarini screen_key'e
 * cevirmek icin) hem de POST'ta screen_key/screen_label dogrulamasini
 * kullanir.
 */
public final class ScreenRegistry {

    public record ScreenInfo(String screenKey, String screenLabel, String module) {}

    public static final List<ScreenInfo> ALL = List.of(
            new ScreenInfo("sales.customers.form", "Musteri Tanimlama", "SALES"),
            new ScreenInfo("sales.customers.list", "Musteri Listesi", "SALES"),
            new ScreenInfo("sales.invoices.form", "Satis Faturasi", "SALES"),
            new ScreenInfo("sales.delivery_notes.form", "Irsaliye Olusturma (Satis)", "SALES"),
            new ScreenInfo("sales.vehicles.form", "Arac/Rota Tanimlama", "SALES"),
            new ScreenInfo("sales.van_sales.form", "Sicak Satis", "SALES"),
            new ScreenInfo("sales.returns.form", "Iade Olusturma (Satis)", "SALES"),
            new ScreenInfo("purchases.suppliers.form", "Tedarikci Tanimlama", "PURCHASE"),
            new ScreenInfo("purchases.suppliers.list", "Tedarikci Listesi", "PURCHASE"),
            new ScreenInfo("purchases.invoices.form", "Satin Alma Faturasi", "PURCHASE"),
            new ScreenInfo("purchases.delivery_notes.form", "Gelen Irsaliye Kaydi", "PURCHASE"),
            new ScreenInfo("purchases.returns.form", "Iade Olusturma (Satin Alma)", "PURCHASE"),
            new ScreenInfo("inventory.products.form", "Urun Karti Tanimlama", "INVENTORY"),
            new ScreenInfo("inventory.products.list", "Stok/Urun Listesi", "INVENTORY"),
            new ScreenInfo("finance.accounts.form", "Kasa/Banka Kart Tanimlama", "FINANCE"),
            new ScreenInfo("finance.transactions.form", "Tahsilat/Odeme Girisi", "FINANCE"),
            new ScreenInfo("finance.checks.form", "Cek/Senet Kaydi", "FINANCE"),
            new ScreenInfo("accounting.journal_entries.form", "Yevmiye Fisi Olusturma", "ACCOUNTING"));

    private ScreenRegistry() {}

    public static List<String> screenKeysForModule(String module) {
        return ALL.stream().filter(s -> s.module().equals(module)).map(ScreenInfo::screenKey).toList();
    }

    public static Optional<ScreenInfo> byKey(String screenKey) {
        return ALL.stream().filter(s -> s.screenKey().equals(screenKey)).findFirst();
    }
}
