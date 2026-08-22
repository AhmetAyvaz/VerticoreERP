package com.serp.domain.accounting;

/**
 * PHASE 1 (Muhasebe Altyapısı) — Bilanço'nun Aktif/Pasif ana bölümlerini (Dönen/Duran
 * Varlıklar, KV/UV Yabancı Kaynaklar, Özkaynaklar) chart_of_accounts.account_code'un TDHP
 * grup numarasından (ilk hane) türetir. Gelir Tablosu hesapları (6/7 grubu) bilanço dışıdır,
 * bu sınıfa GİRMEZ (null). bkz. {@link com.serp.service.ChartOfAccountImportService}
 * `defaultAccountTypeFor()` ile AYNI ilk-hane mantığının bilanço-alt-kırılımı hali.
 */
public enum FinancialStatementClass {
    DONEN_VARLIK,
    DURAN_VARLIK,
    KV_YABANCI_KAYNAK,
    UV_YABANCI_KAYNAK,
    OZKAYNAK
}
