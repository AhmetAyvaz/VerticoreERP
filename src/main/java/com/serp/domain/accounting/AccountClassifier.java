package com.serp.domain.accounting;

/**
 * PHASE 1 (Muhasebe Altyapısı) — {@code chart_of_accounts.normal_balance} ve
 * {@code financial_statement_class} alanlarının TEK KAYNAĞI: hem V27 migration'ın SQL
 * backfill'i (bu sınıfla BİREBİR aynı mantık, iki yerde AYRI AYRI bakım gerektirmemesi için
 * bilinçli olarak basit tutuldu) hem de YENİ hesap oluşturulduğunda (bkz.
 * {@code ChartOfAccountController.create()}, {@code ChartOfAccountImportService}) bu iki
 * alanın TUTARLI türetilmesini sağlar.
 */
public final class AccountClassifier {

    private AccountClassifier() {}

    /** account_type (AKTIF/PASIF/GELIR/GIDER) -&gt; normal bakiye yönü. Tanımsız/bilinmeyen
     * türlerde null döner (ör. henüz account_type atanmamış bir satır). */
    public static PostingSide normalBalanceFor(String accountType) {
        if (accountType == null) {
            return null;
        }
        return switch (accountType) {
            case "AKTIF", "GIDER" -> PostingSide.DEBIT;
            case "PASIF", "GELIR" -> PostingSide.CREDIT;
            default -> null;
        };
    }

    /** account_code'un TDHP grup numarasından (ilk hane) Bilanço sınıfını türetir; 6/7
     * (Gelir Tablosu) ve tanınmayan öneklerde null döner (bilanço dışı). */
    public static FinancialStatementClass financialStatementClassFor(String accountCode) {
        if (accountCode == null || accountCode.isBlank()) {
            return null;
        }
        return switch (accountCode.charAt(0)) {
            case '1' -> FinancialStatementClass.DONEN_VARLIK;
            case '2' -> FinancialStatementClass.DURAN_VARLIK;
            case '3' -> FinancialStatementClass.KV_YABANCI_KAYNAK;
            case '4' -> FinancialStatementClass.UV_YABANCI_KAYNAK;
            case '5' -> FinancialStatementClass.OZKAYNAK;
            default -> null;
        };
    }
}
