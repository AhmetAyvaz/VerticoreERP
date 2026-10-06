package com.serp.security.rbac;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Yetki sisteminin TEK kaynağı (madde 242 kapanış planı adım 4 - test.md SIS-02/SIS-03). Her ekran (sayfa) burada
 * BİR KEZ tanımlanır ve aynı tanım dört yerde kullanılır:
 * <ol>
 *   <li>{@code permissions} tablosu (Rol ve İzin Yönetimi ağacı) - uygulama açılışında senkronlanır
 *       ({@code PermissionCatalogSync});</li>
 *   <li>sol menü görünürlüğü ({@code MenuService}) - {@link Page#routes()};</li>
 *   <li>frontend rota koruması - {@code GET /api/config/route-permissions};</li>
 *   <li>API yetkilendirmesi ({@link ApiPermissionResolver}) - {@link Page#apis()} + HTTP metodu/işlem.</li>
 * </ol>
 *
 * <p>Anlam: MODULE anahtarı modülün TAMAMINI verir; PAGE anahtarı yalnızca o ekranı GÖRÜNTÜLEME; BUTTON anahtarı
 * yalnızca o işlemi (ve dolaylı olarak ekranı görüntülemeyi) verir. "Özel yetki"ler ({@link Special}) sayfa dışı
 * yeteneklerdir (ör. e-Defter imzalama, minimum fiyatın altında satış) ve servis kodunda doğrudan kontrol edilir.
 *
 * <p>Bu dosyaya yeni bir ekran/API eklendiğinde {@code ApiPermissionCoverageTest} her REST ucunun bir izne
 * çözüldüğünü, {@code MenuPermissionCoverageTest} her menü girdisinin bir sayfaya bağlandığını doğrular.
 */
public final class PermissionCatalog {

    private PermissionCatalog() {}

    /** Buton/işlem türleri - anahtar {@code <SAYFA>.<ACTION>} (mevcut V67/madde 115 adlandırmasıyla aynı). */
    public enum Action {
        CREATE("Ekle"),
        UPDATE("Düzenle"),
        DELETE("Sil"),
        EXPORT("Dışa Aktar"),
        IMPORT("İçe Aktar"),
        SUBMIT("Onaya Gönder"),
        APPROVE("Onayla"),
        CANCEL("İptal Et"),
        SEND("Gönder"),
        ACCEPT("Kabul Et"),
        REJECT("Reddet"),
        SEND_GIB("GİB İşlemleri (Gönder/Sorgula)"),
        CONVERT_ORDER("Siparişe Dönüştür"),
        CONVERT_DESPATCH("İrsaliyeye Dönüştür"),
        CONVERT_INVOICE("Faturaya Dönüştür"),
        POST("Kesinleştir / Muhasebeleştir"),
        REVERSE("Ters Kayıt"),
        INVITE("Davet Et"),
        FORCE_LOGOUT("Oturumu Sonlandır"),
        EDIT("Ayarları Değiştir");

        private final String label;

        Action(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Module(String key, String label) {}

    /**
     * @param key     izin anahtarı (ör. {@code SALES.INVOICES}) - aynı zamanda "görüntüle" izni
     * @param module  modül anahtarı (ağaçtaki üst düğüm; anahtarın ilk segmenti)
     * @param routes  bu ekrana ait frontend rota önekleri (menü + rota koruması); boş olabilir (yalnız API)
     * @param apis    bu ekrana ait REST önekleri (en uzun önek kazanır)
     * @param actions ekranın butonları
     */
    public record Page(String key, String module, String label, List<String> routes, List<String> apis,
            List<Action> actions) {

        public String actionKey(Action a) {
            return key + "." + a.name();
        }

        public boolean has(Action a) {
            return actions.contains(a);
        }
    }

    /** Sayfaya bağlı olmayan özel yetenek - {@code parentKey} ağaçta altında görüneceği sayfa/modül. */
    public record Special(String key, String module, String parentKey, String label) {}

    private static final List<Action> CRUD = List.of(Action.CREATE, Action.UPDATE, Action.DELETE);
    private static final List<Action> CRUD_EXPORT = List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.EXPORT);
    private static final List<Action> VIEW_ONLY = List.of();
    private static final List<Action> REPORT = List.of(Action.EXPORT);
    private static final List<Action> SETTINGS = List.of(Action.EDIT);
    /** İrsaliye ekranları (satış ve alış aynı API'yi paylaşır - bkz. {@link ApiPermissionResolver}). */
    private static final List<Action> DOCUMENT_ACTIONS = List.of(Action.CREATE, Action.UPDATE, Action.DELETE,
            Action.SUBMIT, Action.APPROVE, Action.CANCEL, Action.SEND_GIB, Action.CONVERT_INVOICE);

    public static final List<Module> MODULES = List.of(
            new Module("SALES", "Satış & Pazarlama"),
            new Module("PURCHASE", "Satın Alma"),
            new Module("INVENTORY", "Stok & Depo"),
            new Module("WMS", "Depo & Lojistik (WMS)"),
            new Module("PRICING", "Fiyat ve Anlaşma Yönetimi"),
            new Module("FINANCE", "Finans & Kasa/Banka"),
            new Module("ACCOUNTING", "Muhasebe"),
            new Module("EDEFTER", "e-Defter"),
            new Module("HR", "İnsan Kaynakları"),
            new Module("STOREFRONT", "E-Ticaret (Vitrin)"),
            new Module("USERS", "Kullanıcı Yönetimi"),
            new Module("SYSTEM", "Sistem"));

    public static final List<Page> PAGES;
    public static final List<Special> SPECIALS;

    static {
        List<Page> p = new ArrayList<>();

        // ── SATIŞ ────────────────────────────────────────────────────────────────────────────────
        p.add(page("SALES.CUSTOMERS", "Müşteri Listesi", r("/sales/customers"), a("/api/sales/customers"), CRUD_EXPORT));
        p.add(page("SALES.CUSTOMER_GROUPS", "Müşteri Grup Listesi", r("/sales/settings/customer-groups"),
                a("/api/customer-groups"), CRUD));
        p.add(page("SALES.REPS", "Plasiyer Listesi", r("/sales/representatives"), a("/api/sales-representatives"), CRUD));
        p.add(page("SALES.OFFERS", "Teklif Listesi", r("/sales/offers"),
                a("/api/sales/offers", "/api/sales/short-close/offers"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.SEND, Action.ACCEPT, Action.REJECT,
                        Action.CANCEL, Action.CONVERT_ORDER)));
        p.add(page("SALES.ORDERS", "Sipariş Listesi", r("/sales/orders"),
                a("/api/sales/orders", "/api/sales/short-close/orders"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.SUBMIT, Action.APPROVE, Action.CANCEL,
                        Action.CONVERT_DESPATCH, Action.CONVERT_INVOICE)));
        p.add(page("SALES.DELIVERY_NOTES", "Giden İrsaliyeler", r("/sales/delivery-notes"),
                a("/api/sales/short-close/delivery-notes"), DOCUMENT_ACTIONS));
        p.add(page("SALES.INVOICES", "Giden Faturalar", r("/sales/invoices"),
                a("/api/sales/invoices", "/api/sales/bulk-invoicing", "/api/sales/source-documents"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.EXPORT, Action.SUBMIT, Action.APPROVE,
                        Action.CANCEL, Action.SEND_GIB)));
        p.add(page("SALES.RETURNS", "Satış İadeleri", r("/sales/returns"), a(), List.of(Action.CREATE, Action.APPROVE, Action.CANCEL)));
        p.add(page("SALES.POS_TERMINAL", "POS Terminali", r("/sales/pos/terminal"), a(),
                List.of(Action.CREATE, Action.CANCEL)));
        p.add(page("SALES.POS_OPERATIONS", "POS Operasyon & Kasa Yönetimi", r("/sales/pos-operations"),
                a("/api/pos", "/api/sales/pos-receipts"), List.of(Action.CREATE, Action.UPDATE, Action.CANCEL,
                        Action.POST)));
        p.add(page("SALES.VAN_SALES", "Araç (Sıcak) Satış", r(),
                a("/api/sales/van-sales", "/api/sales/vehicle-loading", "/api/sales/vehicle-reconciliation",
                        "/api/sales/vehicles"), List.of(Action.CREATE)));
        p.add(page("SALES.MOVEMENTS_REPORT", "Satış Hareketleri", r("/sales/reports/movements"), a(), REPORT));
        p.add(page("SALES.B2B_ANALYSIS", "Müşteri Bazlı Satış Analizi", r("/reports/b2b-sales-analysis"),
                a("/api/reports/b2b-sales-analysis"), REPORT));
        p.add(page("SALES.CONSIGNMENT_SETTLEMENT", "Konsinye Sat", r("/inventory/consignment-settlement"),
                a("/api/inventory/consignment/consume"), List.of(Action.CREATE)));

        // ── SATIN ALMA ───────────────────────────────────────────────────────────────────────────
        p.add(page("PURCHASE.SUPPLIERS", "Tedarikçi Listesi", r("/purchases/suppliers"), a("/api/purchases/suppliers"),
                CRUD_EXPORT));
        p.add(page("PURCHASE.SUPPLIER_GROUPS", "Tedarikçi Grup Listesi", r("/purchases/settings/supplier-groups"),
                a("/api/supplier-groups"), CRUD));
        p.add(page("PURCHASE.REQUISITIONS", "Satınalma Talepleri", r("/purchases/requisitions"),
                a("/api/purchases/requisitions"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.SUBMIT, Action.APPROVE, Action.REJECT)));
        p.add(page("PURCHASE.ORDERS", "Satın Alma Siparişleri", r("/purchases/orders"), a("/api/purchases/orders"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.SUBMIT, Action.APPROVE, Action.CANCEL,
                        Action.CONVERT_DESPATCH, Action.CONVERT_INVOICE)));
        p.add(page("PURCHASE.INVOICES", "Gelen Faturalar", r("/purchases/invoices"), a("/api/purchases/invoices"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.EXPORT, Action.SUBMIT, Action.APPROVE,
                        Action.CANCEL, Action.SEND_GIB)));
        p.add(page("PURCHASE.DELIVERY_NOTES", "Gelen İrsaliyeler", r("/purchases/delivery-notes"), a(),
                DOCUMENT_ACTIONS));
        p.add(page("PURCHASE.RETURNS", "Satın Alma İadeleri", r("/purchases/returns"), a(),
                List.of(Action.CREATE, Action.APPROVE, Action.CANCEL, Action.SEND_GIB)));
        p.add(page("PURCHASE.INBOUND_EDOCUMENTS", "Gelen e-Belgeler", r("/purchases/inbound-edocuments"),
                a("/api/purchases/inbound-edocuments"), List.of(Action.CREATE, Action.UPDATE, Action.REJECT)));
        p.add(page("PURCHASE.MOVEMENTS_REPORT", "Satın Alma Hareketleri", r("/purchases/reports/movements"), a(),
                REPORT));
        p.add(page("PURCHASE.SUPPLIER_ANALYSIS", "Tedarikçi Bazlı Satın Alma ve Ürün Analizi",
                r("/purchases/reports/supplier-purchase-analysis"),
                a("/api/reports/supplier-purchase-analysis", "/api/purchases/reports"), REPORT));
        p.add(page("PURCHASE.CONSIGNMENT_SETTLEMENT", "Konsinye Al", r("/inventory/consignment-settlement-purchase"),
                a("/api/inventory/consignment/receive"), List.of(Action.CREATE)));

        // ── STOK ─────────────────────────────────────────────────────────────────────────────────
        p.add(page("INVENTORY.PRODUCTS", "Stok/Ürün Listesi", r("/inventory/products"), a("/api/inventory/products"),
                CRUD_EXPORT));
        p.add(page("INVENTORY.VOUCHERS", "Stok Fiş Listesi", r("/inventory/vouchers"),
                a("/api/inventory/vouchers", "/api/inventory/scrap", "/api/inventory/stock-movements/opening",
                        "/api/inventory/stock-transfers"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.APPROVE, Action.CANCEL)));
        p.add(page("INVENTORY.CATEGORIES", "Kategori İlişki Listesi", r("/inventory/settings/categories"),
                a("/api/inventory/categories"), CRUD));
        p.add(page("INVENTORY.PRODUCT_TYPES", "Ürün Tip Listesi", r("/inventory/settings/product-types"),
                a("/api/inventory/product-types"), CRUD));
        p.add(page("INVENTORY.UNITS", "Birim Tanımlama", r("/inventory/settings/units"), a("/api/inventory/units"), CRUD));
        p.add(page("INVENTORY.WAREHOUSES", "Depo Listesi", r("/inventory/warehouses"), a("/api/inventory/warehouses"),
                CRUD));
        p.add(page("INVENTORY.STOCK_COUNTINGS", "Stok Sayım", r("/inventory/counting"), a("/api/inventory/counting"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.APPROVE, Action.CANCEL)));
        p.add(page("INVENTORY.CURRENT_STATUS", "Anlık Stok Durumu", r("/inventory/reports/current-status"),
                a("/api/inventory/reports/current-status"), REPORT));
        p.add(page("INVENTORY.MOVEMENTS", "Stok Hareketleri", r("/inventory/reports/movements"),
                a("/api/inventory/stock-movements", "/api/inventory/reports/audit-trail"), REPORT));
        p.add(page("INVENTORY.REORDER_ALERTS", "Kritik Stok Alarmı", r("/inventory/reports/reorder-alerts"),
                a("/api/inventory/reports/reorder-alerts"), REPORT));
        p.add(page("INVENTORY.STOCK_VALUATION", "Stok Değerleme Raporu", r("/inventory/reports/stock-valuation"),
                a("/api/inventory/stock-valuation"), REPORT));
        p.add(page("INVENTORY.EXPIRING_LOTS", "SKT Yaklaşan / Geçen Stok", r("/inventory/reports/expiring-lots"),
                a("/api/inventory/stock-lots/expiring"), REPORT));
        p.add(page("INVENTORY.TRACEABILITY", "Seri/Lot İzlenebilirlik Matrisi", r("/inventory/reports/traceability"),
                a("/api/inventory/traceability"), REPORT));
        p.add(page("INVENTORY.CONSIGNMENT_STOCK", "Konsinye Stok Durumu", r("/inventory/reports/consignment-stock"),
                a("/api/inventory/consignment-balances", "/api/inventory/consignment"), REPORT));

        // ── WMS ──────────────────────────────────────────────────────────────────────────────────
        p.add(page("WMS.LOCATIONS", "Depo Lokasyon Listesi", r("/inventory/warehouse-locations"),
                a("/api/inventory/warehouse-locations"), CRUD));
        p.add(page("WMS.INBOUND", "Mal Kabul Listesi", r("/wms/inbound"), a("/api/wms/inbound"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.APPROVE, Action.CANCEL)));
        p.add(page("WMS.PUTAWAY", "Lokasyon Yerleştirme", r("/wms/putaway"), a("/api/wms/inbound/putaway"),
                List.of(Action.UPDATE)));
        p.add(page("WMS.OUTBOUND", "Sevkiyat Listesi", r("/wms/outbound"), a("/api/wms/outbound"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.APPROVE, Action.CANCEL)));
        p.add(page("WMS.CAPACITY_REPORT", "Depo Doluluk Raporu", r("/wms/reports/capacity"),
                a("/api/wms/reports/capacity"), REPORT));
        p.add(page("WMS.LOCATION_INVENTORY", "Lokasyon Stok Raporu", r("/wms/reports/location-inventory"),
                a("/api/wms/reports/location-inventory"), REPORT));

        // ── FİYAT ────────────────────────────────────────────────────────────────────────────────
        p.add(page("PRICING.PRICE_LISTS", "Fiyat Listeleri", r("/pricing/price-lists"),
                a("/api/v1/pricing/price-lists", "/api/v1/pricing/batch-update"), CRUD));
        p.add(page("PRICING.AGREEMENTS", "Cari Anlaşmalar", r("/pricing/agreements", "/pricing/group-agreements"),
                a("/api/v1/pricing/agreements"), List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.APPROVE)));
        p.add(page("PRICING.CAMPAIGNS", "Kampanyalar", r("/pricing/campaigns"), a("/api/v1/pricing/campaigns"), CRUD));
        p.add(page("PRICING.HISTORY", "Fiyat Override Geçmişi", r("/pricing/history"),
                a("/api/v1/pricing/audit-logs"), REPORT));

        // ── FİNANS ───────────────────────────────────────────────────────────────────────────────
        p.add(page("FINANCE.ACCOUNTS", "Kasa/Banka Listesi", r("/finance/accounts"), a("/api/finance/accounts"), CRUD));
        p.add(page("FINANCE.TRANSACTIONS", "Tahsilat/Ödeme Giriş Listesi", r("/finance/transactions"),
                a("/api/finance/payments", "/api/finance/checks", "/api/finance/internal-transfers"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.CANCEL)));
        p.add(page("FINANCE.CHECK_PORTFOLIO", "Çek/Senet Portföyü", r("/finance/check-portfolio"), a("/api/finance/checks"), REPORT));
        p.add(page("FINANCE.CHEQUE_REVIEW", "Çek/Senet Teyit", r("/finance/cheque-review"), a("/api/finance/store-cheques"),
                List.of(Action.UPDATE, Action.APPROVE, Action.REJECT)));
        p.add(page("FINANCE.TRANSFER_MATCHING", "Havale Eşleştirme", r("/finance/transfer-matching"), a("/api/finance/bank-statements"),
                List.of(Action.CREATE, Action.UPDATE)));
        // Cari mahsup, eskiden yalnızca Admin/Müdür'e açıktı - normal tahsilat/ödeme izninden AYRI tutulur.
        p.add(page("FINANCE.BALANCE_OFFSET", "Cari Mahsup", r(), a("/api/finance/balance-offset"),
                List.of(Action.CREATE)));
        p.add(page("FINANCE.MEAL_TICKET_PROVIDERS", "Yemek Çeki Firma Listesi", r("/finance/meal-tickets"),
                a("/api/finance/meal-tickets/providers"), CRUD));
        p.add(page("FINANCE.MEAL_TICKET_RECONCILIATION", "Yemek Çeki Dönem Mutabakatı",
                r("/finance/meal-tickets/reconciliation"), a("/api/finance/meal-tickets"),
                List.of(Action.POST, Action.REVERSE)));
        p.add(page("FINANCE.CASH_BANK_BALANCES", "Kasa & Banka Anlık Bakiye Raporu",
                r("/finance/reports/cash-bank-balances"),
                a("/api/finance/reports/cash-bank-balances", "/api/finance/reports/daily-cash",
                        "/api/finance/reports/account-statement", "/api/finance/reports/cash-flow-projection"), REPORT));
        p.add(page("FINANCE.CUSTOMER_AGING", "Müşteri Alacak ve Yaşlandırma Raporu",
                r("/finance/reports/customer-aging"), a("/api/reports/aging-analysis"), REPORT));
        p.add(page("FINANCE.SUPPLIER_AGING", "Tedarikçi Borç ve Yaşlandırma Raporu",
                r("/finance/reports/supplier-aging"), a("/api/reports/supplier-aging"), REPORT));
        p.add(page("FINANCE.PROFIT_LOSS", "Gelir - Gider ve Özet Gelir Tablosu",
                r("/finance/reports/profit-loss-statement"), a("/api/finance/reports/profit-loss-statement"), REPORT));

        // ── MUHASEBE ─────────────────────────────────────────────────────────────────────────────
        p.add(page("ACCOUNTING.CHART_OF_ACCOUNTS", "Tek Düzen Hesap Planı", r("/accounting/chart-of-accounts"),
                a("/api/accounting/chart-of-accounts"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.EXPORT, Action.IMPORT)));
        p.add(page("ACCOUNTING.FISCAL_YEARS", "Mali Yıl", r("/accounting/fiscal-years"),
                a("/api/accounting/fiscal-years"), List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.APPROVE)));
        p.add(page("ACCOUNTING.JOURNAL_ENTRIES", "Yevmiye Fiş Listesi", r("/accounting/journal-entries"),
                a("/api/accounting/journal-entries"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.POST, Action.REVERSE)));
        p.add(page("ACCOUNTING.PROFESSIONAL_RECEIPTS", "e-SMM / e-Müstahsil Makbuzu",
                r("/accounting/operations/professional-receipts"), a("/api/accounting/professional-receipts"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.APPROVE, Action.CANCEL, Action.SEND_GIB)));
        p.add(page("ACCOUNTING.FIXED_ASSETS", "Duran Varlıklar ve Amortisman", r("/accounting/operations/fixed-assets"),
                a("/api/accounting/fixed-assets"), List.of(Action.CREATE, Action.UPDATE, Action.POST)));
        p.add(page("ACCOUNTING.FX_REVALUATION", "Kur Değerleme", r("/accounting/operations/fx-revaluation"),
                a("/api/accounting/fx-revaluation"), List.of(Action.CREATE, Action.POST, Action.REVERSE)));
        p.add(page("ACCOUNTING.NOTE_REDISCOUNT", "Senet Reeskontu", r("/accounting/operations/note-rediscount"),
                a("/api/accounting/note-rediscount"), List.of(Action.CREATE, Action.POST, Action.REVERSE)));
        p.add(page("ACCOUNTING.PERIOD_END", "Dönem Sonu Kapanış", r("/accounting/operations/period-end-close"),
                a("/api/accounting/period-end"), List.of(Action.POST, Action.REVERSE)));
        p.add(page("ACCOUNTING.BALANCE_SHEET", "Bilanço", r("/accounting/reports/balance-sheet"),
                a("/api/accounting/reports/balance-sheet"), REPORT));
        p.add(page("ACCOUNTING.INCOME_STATEMENT", "Gelir Tablosu", r("/accounting/reports/income-statement"),
                a("/api/accounting/reports/income-statement"), REPORT));
        p.add(page("ACCOUNTING.JOURNAL_BOOK", "Yevmiye Defteri", r("/accounting/reports/journal-book"),
                a("/api/accounting/reports/journal-book"), REPORT));
        p.add(page("ACCOUNTING.LEDGER", "Muavin Defter", r("/accounting/reports/ledger"),
                a("/api/accounting/reports/ledger"), REPORT));
        p.add(page("ACCOUNTING.SUB_LEDGER_RECONCILIATION", "Alt Defter / Mizan Mutabakatı",
                r("/accounting/reports/sub-ledger-reconciliation"), a("/api/accounting/sub-ledger-reconciliation"),
                REPORT));
        p.add(page("ACCOUNTING.TAX_DECLARATIONS", "Beyanname Hazırlık (Ba/Bs · KDV · Muhtasar)",
                r("/accounting/reports/tax-declarations"), a("/api/accounting/tax-declarations"),
                List.of(Action.EXPORT, Action.POST)));
        p.add(page("ACCOUNTING.TRANSACTIONS_REPORT", "Muhasebe Hareketleri", r("/accounting/reports/transactions"), a(),
                REPORT));
        p.add(page("ACCOUNTING.TRIAL_BALANCE", "Mizan", r("/accounting/reports/trial-balance"),
                a("/api/accounting/reports/trial-balance"), REPORT));
        p.add(page("ACCOUNTING.ACCOUNT_MAPPINGS", "Cari Hesap Bağlantısı", r("/accounting/setup/account-mappings"),
                a("/api/accounting/account-mappings"), CRUD));
        p.add(page("ACCOUNTING.ACCOUNT_ROLES", "Muhasebe Hesap Tanımları", r("/accounting/setup/account-roles"),
                a("/api/accounting/account-roles"), List.of(Action.UPDATE, Action.DELETE)));
        p.add(page("ACCOUNTING.CASH_BANK_ACCOUNT_MAPPINGS", "Banka/Kasa Hesap Bağlantısı",
                r("/accounting/setup/cash-bank-account-mappings"), a(), CRUD));
        p.add(page("ACCOUNTING.PAYROLL_ACCOUNT_MAPPINGS", "Personel Hesap Bağlantısı",
                r("/accounting/setup/payroll-account-mappings"), a("/api/accounting/payroll-account-mappings"), CRUD));
        p.add(page("ACCOUNTING.PRODUCT_ACCOUNT_MAPPINGS", "Stok Hesap Bağlantısı",
                r("/accounting/setup/product-account-mappings"), a("/api/accounting/product-account-mappings"), CRUD));
        p.add(page("ACCOUNTING.TAX_ACCOUNT_MAPPINGS", "Vergi Hesap Bağlantısı",
                r("/accounting/setup/tax-account-mappings"), a("/api/accounting/vat-rate-account-mappings"), CRUD));
        p.add(page("ACCOUNTING.SPECIAL_TAXES", "Özel Vergi Listesi", r("/accounting/setup/special-taxes"),
                a("/api/accounting/special-taxes"), CRUD));
        p.add(page("ACCOUNTING.TAX_REFERENCE", "Vergi Kodları (Tevkifat / İstisna / Stopaj)", r("/accounting/setup/tax-reference"),
                a("/api/accounting/tax-reference"), CRUD));
        p.add(page("ACCOUNTING.LEGAL_RATES", "Yasal Oranlar ve Eşikler", r("/accounting/setup/legal-rates"),
                a("/api/accounting/legal-rates"), List.of(Action.CREATE)));
        p.add(page("ACCOUNTING.CURRENCIES", "Para Birimleri", r("/accounting/setup/currencies"), a(), CRUD));
        p.add(page("ACCOUNTING.INVOICE_SCENARIOS", "Fatura Senaryoları", r("/accounting/setup/invoice-scenarios"), a(),
                CRUD));
        p.add(page("ACCOUNTING.INVOICE_TYPES", "Fatura Tipleri", r("/accounting/setup/invoice-types"), a(), CRUD));
        p.add(page("ACCOUNTING.PAYMENT_TYPES", "Ödeme Tipleri", r("/accounting/setup/payment-types"), a(), CRUD));
        p.add(page("ACCOUNTING.TAX_OFFICES", "Vergi Daireleri", r("/accounting/setup/tax-offices"), a(), CRUD));
        p.add(page("ACCOUNTING.VAT_RATES", "KDV Oranları", r("/accounting/setup/vat-rates"), a(), CRUD));
        p.add(page("ACCOUNTING.EXCHANGE_RATES", "Döviz Kurları", r("/settings/exchange-rates"), a("/api/exchange-rates"),
                List.of(Action.UPDATE)));

        // ── E-DEFTER ─────────────────────────────────────────────────────────────────────────────
        // İşlem yetkileri (numaralandır/üret/imzala/gönder/...) aşağıda Special olarak - EdefterController'lar bunları
        // doğrudan kontrol eder (görev ayrılığı, spec §58/§63).
        p.add(page("EDEFTER.PERIODS", "e-Defter Listesi", r("/accounting/operations/e-defter"),
                a("/api/v1/edefter"), VIEW_ONLY));
        p.add(page("EDEFTER.RULE_VERSIONS", "e-Defter Kural Parametreleri", r("/accounting/setup/edefter-rules"),
                a("/api/v1/edefter/rule-versions"), VIEW_ONLY));

        // ── İK ───────────────────────────────────────────────────────────────────────────────────
        p.add(page("HR.EMPLOYEES", "Personel Listesi", r("/hr/operations/employees"),
                a("/api/hr/employees", "/api/hr/documents"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.EXPORT)));
        p.add(page("HR.ATTENDANCE", "Aylık Puantaj (Devam Cetveli)", r("/hr/operations/attendance"),
                a("/api/hr/payroll/attendance"), List.of(Action.UPDATE)));
        p.add(page("HR.GARNISHMENTS", "İcra / Nafaka Dosyaları", r("/hr/operations/garnishments"),
                a("/api/hr/garnishments"), CRUD));
        p.add(page("HR.LEAVE_REQUESTS", "İzin Talepleri Listesi", r("/hr/operations/leave-requests"),
                a("/api/hr/leave-requests"), List.of(Action.CREATE, Action.APPROVE, Action.REJECT)));
        p.add(page("HR.PAYROLL", "Aylık Bordro & Maaş Tahakkuk Listesi", r("/hr/operations/payroll"),
                a("/api/hr/payroll"), List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.EXPORT, Action.POST)));
        p.add(page("HR.SEVERANCE", "Kıdem & İhbar Tazminatı Hesaplama", r("/hr/operations/severance"),
                a("/api/hr/severance"), List.of(Action.CREATE, Action.POST)));
        p.add(page("HR.COST_ANALYSIS", "Personel Maliyet & Departman Analizi", r("/hr/reports/cost-analysis"),
                a("/api/hr/reports/cost-analysis"), REPORT));
        p.add(page("HR.DEPARTMENTS", "Departman Listesi", r("/hr/setup/departments"), a(), CRUD));
        p.add(page("HR.EMPLOYMENT_TYPES", "Çalışma Türü Listesi", r("/hr/setup/employment-types"), a(), CRUD));
        p.add(page("HR.LEAVE_TYPES", "İzin Türü Listesi", r("/hr/setup/leave-types"), a(), CRUD));
        p.add(page("HR.TITLES", "Unvan Listesi", r("/hr/setup/titles"), a(), CRUD));
        p.add(page("HR.LEAVE_TYPE_RULES", "İzin Hak Ediş Kuralları", r("/hr/setup/leave-type-rules"),
                a("/api/hr/setup/leave-type-rules"), CRUD));
        p.add(page("HR.PAYROLL_ITEM_DEFINITIONS", "Bordro Kalem Tanımları", r("/hr/setup/payroll-item-definitions"),
                a("/api/hr/payroll/item-definitions"), CRUD));
        p.add(page("HR.PAYROLL_PARAMETERS", "Yıl-Bazlı Bordro Parametreleri", r("/hr/setup/payroll-parameters"),
                a("/api/hr/setup/payroll-parameters"), CRUD));
        p.add(page("HR.DRIVERS", "Şoför ve Araç Listesi", r("/inventory/drivers"), a("/api/inventory/drivers"), CRUD));

        // ── E-TİCARET (VİTRİN) - bkz. docs/VITRIN_TASARIM_BELGESI.md §4 (Faz S) ──────────────────────
        p.add(page("STOREFRONT.STOREFRONTS", "Vitrinler", r("/storefront/storefronts"), a("/api/storefront/storefronts"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.EDIT)));
        p.add(page("STOREFRONT.PRODUCTS", "Vitrin Ürünleri", r("/storefront/products"), a("/api/storefront/products"), CRUD));
        p.add(page("STOREFRONT.CONTENT", "Vitrin Kategorileri ve İçerik", r("/storefront/content"),
                a("/api/storefront/categories", "/api/storefront/pages"), CRUD));
        p.add(page("STOREFRONT.APPLICATIONS", "Bayi Başvuruları", r("/storefront/applications"), a("/api/storefront/applications"),
                List.of(Action.APPROVE, Action.REJECT)));
        p.add(page("STOREFRONT.ACCOUNTS", "Vitrin Hesapları", r("/storefront/accounts"), a("/api/storefront/accounts"),
                List.of(Action.UPDATE, Action.EDIT)));
        p.add(page("STOREFRONT.ORDERS", "Vitrin Siparişleri ve Talepleri", r("/storefront/requests"), a("/api/storefront/orders"),
                List.of(Action.UPDATE, Action.APPROVE, Action.REJECT, Action.CANCEL, Action.EXPORT)));

        // ── KULLANICI YÖNETİMİ ───────────────────────────────────────────────────────────────────
        p.add(page("USERS.LIST", "Kullanıcı Listesi", r("/users"), a("/api/users"),
                List.of(Action.CREATE, Action.UPDATE, Action.DELETE, Action.INVITE, Action.FORCE_LOGOUT)));
        p.add(page("USERS.ROLES", "Rol ve İzin Yönetimi", r("/roles"), a("/api/roles", "/api/permissions"), CRUD));
        p.add(page("USERS.AUDIT_LOGS", "Denetim İzi ve Güvenlik Hareket Logları", r("/audit-logs"),
                a("/api/audit-logs"), REPORT));
        p.add(page("USERS.SECURITY_SETTINGS", "Şifre Politikası ve Güvenlik Ayarları", r("/security-settings"), a(),
                SETTINGS));

        // ── SİSTEM ───────────────────────────────────────────────────────────────────────────────
        p.add(page("SYSTEM.CONTROL_PANEL", "Kontrol Paneli", r("/system/control-panel"),
                a("/api/settings/parameters", "/api/settings/parameter-catalog", "/api/field-definitions",
                        "/api/admin/data-audit", "/api/settings/excel"),
                List.of(Action.EDIT, Action.IMPORT, Action.EXPORT)));
        p.add(page("SYSTEM.NUMERATORS", "Numaratör Yönetimi", r("/settings/numerators"), a("/api/numerators"), CRUD));
        p.add(page("SYSTEM.WORKFLOWS", "İş Akışı (Durum Geçişleri)", r("/settings/workflows"),
                a("/api/settings/workflows", "/api/approvals/rules"), CRUD));
        p.add(page("SYSTEM.COMPANY_PROFILE", "Şirket Profili", r("/system/company-profile"), a("/api/company"),
                SETTINGS));
        p.add(page("SYSTEM.EMAIL_SETTINGS", "E-Mail (SMTP) Ayarları", r("/system/email-settings"),
                a("/api/settings/email", "/api/system/email-settings"), SETTINGS));
        p.add(page("SYSTEM.SMS_SETTINGS", "SMS Ayarları", r("/system/sms-settings"), a("/api/system/sms-settings"),
                SETTINGS));
        p.add(page("SYSTEM.DOCUMENT_TEMPLATES", "Belge Şablonları", r("/settings/document-templates"),
                a("/api/settings/document-templates"), SETTINGS));
        p.add(page("FINANCE.PAYMENT_TERMS", "Ödeme Koşulları", r("/settings/payment-terms"),
                a("/api/settings/payment-terms"), CRUD));
        p.add(page("SYSTEM.INTEGRATIONS", "Entegrasyonlar", r("/system/integrations"), a("/api/settings/integrations"),
                CRUD));

        PAGES = Collections.unmodifiableList(p);

        SPECIALS = List.of(
                new Special("EDEFTER.PRECHECK", "EDEFTER", "EDEFTER.PERIODS", "Ön Kontrol Çalıştır"),
                new Special("EDEFTER.NUMBER", "EDEFTER", "EDEFTER.PERIODS", "Numaralandır ve Kilitle"),
                new Special("EDEFTER.GENERATE", "EDEFTER", "EDEFTER.PERIODS", "Defter Dosyası Üret"),
                new Special("EDEFTER.SIGN", "EDEFTER", "EDEFTER.PERIODS", "İmzala"),
                new Special("EDEFTER.SUBMIT", "EDEFTER", "EDEFTER.PERIODS", "GİB'e Gönder"),
                new Special("EDEFTER.ARCHIVE", "EDEFTER", "EDEFTER.PERIODS", "Arşivle / Arşiv Doğrula"),
                new Special("EDEFTER.CORRECT", "EDEFTER", "EDEFTER.PERIODS", "Düzeltme Vakası Oluştur/Uygula"),
                new Special("EDEFTER.ADMIN", "EDEFTER", "EDEFTER.RULE_VERSIONS",
                        "e-Defter Yönetimi (etkinleştirme, kural parametreleri)"),
                new Special("CAN_OVERRIDE_CONTRACT_PRICE", "PRICING", "PRICING.AGREEMENTS",
                        "Belgede Sözleşme Fiyatını Değiştirebilir"),
                new Special("CAN_SELL_BELOW_MIN_PRICE", "PRICING", "PRICING.PRICE_LISTS",
                        "Minimum Fiyatın Altında Satabilir"),
                // test.md SEC-02 - şifre/sır/API anahtarı/hesap kodu/vergi dilimi parametreleri normal parametre
                // düzenleme izninden daha yüksek bir yetki ister (bkz. ApiPermissionResolver#isSensitiveParameter).
                new Special("SYSTEM.SENSITIVE_PARAMETERS", "SYSTEM", "SYSTEM.CONTROL_PANEL",
                        "Hassas Parametreleri Değiştir (şifre, sır, hesap kodu, vergi dilimi)"));
    }

    private static Page page(String key, String label, List<String> routes, List<String> apis, List<Action> actions) {
        return new Page(key, key.substring(0, key.indexOf('.')), label, routes, apis, actions);
    }

    private static List<String> r(String... routes) {
        return List.of(routes);
    }

    private static List<String> a(String... apis) {
        return List.of(apis);
    }

    // ─────────────────────────────── sorgular ───────────────────────────────

    private static final Map<String, Page> BY_KEY = new LinkedHashMap<>();

    static {
        for (Page pg : PAGES) {
            if (BY_KEY.put(pg.key(), pg) != null) {
                throw new IllegalStateException("Yinelenen sayfa anahtarı: " + pg.key());
            }
        }
    }

    public static Optional<Page> page(String key) {
        return Optional.ofNullable(BY_KEY.get(key));
    }

    /** Frontend rotasının ait olduğu ekran - en uzun eşleşen rota öneki ({@code /sales/invoices/form} → Giden Faturalar). */
    public static Optional<Page> pageForRoute(String route) {
        Page best = null;
        int bestLen = -1;
        for (Page p : PAGES) {
            for (String r : p.routes()) {
                boolean match = route.equals(r) || route.startsWith(r + "/");
                if (match && r.length() > bestLen) {
                    best = p;
                    bestLen = r.length();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static volatile List<Node> nodesCache;

    /** Katalogdaki TÜM düğümler (modül, sayfa, buton, özel) - ağaç sırasıyla. */
    public static List<Node> nodes() {
        List<Node> cached = nodesCache;
        if (cached == null) {
            cached = Collections.unmodifiableList(buildNodes());
            nodesCache = cached;
        }
        return cached;
    }

    private static List<Node> buildNodes() {
        List<Node> out = new ArrayList<>();
        int m = 0;
        for (Module mod : MODULES) {
            out.add(new Node(mod.key(), mod.label(), mod.key(), "MODULE", null, m++));
            int pi = 0;
            for (Page pg : PAGES) {
                if (!pg.module().equals(mod.key())) {
                    continue;
                }
                out.add(new Node(pg.key(), pg.label(), mod.key(), "PAGE", mod.key(), pi++));
                int bi = 0;
                for (Action ac : pg.actions()) {
                    out.add(new Node(pg.actionKey(ac), pg.label() + " - " + ac.label(), mod.key(), "BUTTON", pg.key(),
                            bi++));
                }
                for (Special sp : SPECIALS) {
                    if (sp.parentKey().equals(pg.key())) {
                        out.add(new Node(sp.key(), sp.label(), mod.key(), "BUTTON", pg.key(), 100 + bi++));
                    }
                }
            }
        }
        return out;
    }

    /** Ağaç düğümü - {@code permissions} tablosunun bir satırı. */
    public record Node(String key, String label, String module, String level, String parentKey, int sortOrder) {}

    /** Bir anahtarın doğrudan üst düğüm anahtarı (buton → sayfa → modül). */
    public static Optional<String> parentOf(String key) {
        return nodes().stream().filter(n -> n.key().equals(key)).findFirst().map(Node::parentKey);
    }
}
