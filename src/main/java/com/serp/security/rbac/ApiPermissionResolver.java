package com.serp.security.rbac;

import com.serp.security.rbac.PermissionCatalog.Action;
import com.serp.security.rbac.PermissionCatalog.Page;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Bir REST isteğinin (HTTP metodu + yol) hangi izni gerektirdiğini çözer - {@code RbacGuardInterceptor}'ın tek karar
 * kaynağı (madde 242 adım 4, test.md SIS-03). Eskiden yalnızca MODÜL düzeyinde (ör. tüm /api/sales/**) karar
 * veriliyor, bir modüldeki tek bir alt izin modülün TÜM API'sini açıyordu; birçok önek (ör. /api/reports,
 * /api/master-data, /api/numerators) ise hiç korunmuyordu.
 *
 * <p>Kurallar (sırayla): (1) kimliksiz uçlar; (2) oturum açmış herkese açık uçlar (kendi profili, menü/ayar
 * okumaları, fiyat hesaplama, diğer ekranların açılır listelerinde kullanılan <b>referans veri okumaları</b>);
 * (3) birden çok ekranın paylaştığı uçlar (irsaliye, iade, POS, e-belge görüntüleme, katalog verisi yazımı, cari
 * adres/iletişim); (4) katalogdaki sayfa API önekleri - en uzun önek kazanır, işlem HTTP metodundan ve son
 * segmentteki fiilden (approve/cancel/send-to-gib/...) türetilir. Hiçbir kurala uymayan /api/** ucu yalnızca
 * yöneticiye açıktır (varsayılan RET) - {@code ApiPermissionCoverageTest} böyle bir uç kalmadığını doğrular.
 */
public final class ApiPermissionResolver {

    private ApiPermissionResolver() {}

    /** İsteğin gereksinimi. {@link #keys} boşsa ve {@link #kind} ANY_OF ise yalnızca yönetici geçer. */
    public record Requirement(Kind kind, List<String> keys, String reason) {

        public static Requirement open(String reason) {
            return new Requirement(Kind.PUBLIC, List.of(), reason);
        }

        public static Requirement authenticated(String reason) {
            return new Requirement(Kind.AUTHENTICATED, List.of(), reason);
        }

        public static Requirement anyOf(List<String> keys, String reason) {
            return new Requirement(Kind.ANY_OF, List.copyOf(keys), reason);
        }

        public static Requirement adminOnly(String reason) {
            return new Requirement(Kind.ANY_OF, List.of(), reason);
        }
    }

    public enum Kind {
        /** Kimlik doğrulaması bile gerekmez (SecurityConfig permitAll ile aynı). */
        PUBLIC,
        /** Şirketteki her oturum açmış kullanıcı. */
        AUTHENTICATED,
        /** Anahtarlardan en az birine sahip olmak gerekir (yönetici her zaman geçer). */
        ANY_OF
    }

    private static final List<String> PUBLIC_PREFIXES = List.of(
            "/api/auth/", "/api/store/", "/error", "/graphql", "/api/v1/efatura/webhook", "/api/v1/eirsaliye/webhook",
            "/api/v1/edocument/inbound");

    /** Her yöntemde oturum açmış herkese açık (kendi hesabı, sistem geneli okuma/hesaplama, controller içi kontrol). */
    private static final List<String> AUTHENTICATED_ANY_METHOD = List.of(
            "/api/users/me",
            "/api/config",
            "/api/audit-logs/client-event",
            "/api/activity/screen-visit",
            "/api/announcements/active",
            "/api/v1/pricing/calculate",
            "/api/v1/pricing/calculate-batch",
            "/api/v1/pricing/campaigns/simulate",
            // Platform yöneticisi kontrolü controller içinde (PermissionService#requirePlatformAdmin).
            "/api/platform",
            // Onay kutusu: kullanıcı yalnızca kendisine atanmış adımları görür/işler (ApprovalService kontrol eder).
            "/api/approvals/pending",
            "/api/approvals/steps");

    /**
     * Referans veri OKUMALARI: diğer ekranların seçim kutuları (müşteri, ürün, depo, kasa/banka, hesap planı...) ve
     * ekran çerçevesi (şirket profili, parametreler, belge şablonları) bunları kullanır. Yazma işlemleri yine ilgili
     * ekranın buton iznini ister. Belge/rapor verisi (fatura, sipariş, yevmiye, bordro, personel) BURADA DEĞİL.
     */
    private static final List<String> REFERENCE_GET = List.of(
            "/api/sales/customers", "/api/purchases/suppliers", "/api/inventory/products", "/api/inventory/warehouses",
            "/api/inventory/warehouse-locations", "/api/inventory/units", "/api/inventory/categories",
            "/api/inventory/product-types", "/api/inventory/drivers", "/api/inventory/stock-lots",
            "/api/inventory/stock-movements/warehouse-balances", "/api/inventory/stock-transfers/warehouse-balance",
            "/api/finance/accounts", "/api/accounting/chart-of-accounts", "/api/accounting/special-taxes",
            "/api/accounting/tax-reference", "/api/sales-representatives", "/api/customer-groups", "/api/supplier-groups",
            "/api/reports/b2b-sales-analysis/salesmen", "/api/party-addresses", "/api/party-bank-accounts",
            "/api/party-communication-channels", "/api/party-contacts", "/api/master-data", "/api/field-definitions",
            "/api/settings/parameters", "/api/settings/payment-terms", "/api/settings/document-templates",
            "/api/company", "/api/exchange-rates", "/api/document-chain", "/api/audit-logs/by-entity",
            "/api/hr/sgk-absence-reasons", "/api/hr/payroll/item-definitions/active", "/api/sales/vehicles",
            "/api/pos/barcode/parse", "/api/v1/pricing/price-lists", "/api/v1/pricing/campaigns",
            // Uygulama çerçevesi her ekranda okur (açık dönem göstergesi, parametre meta verisi - sırlar maskeli).
            "/api/accounting/fiscal-years", "/api/settings/parameter-catalog");

    /**
     * Başka bir ekranın verisini OKUMAK zorunda olan ekranlar (ekran gezgini testiyle bulundu): ör. İzin Talepleri
     * personel listesini, Satış Hareketleri raporu fatura/irsaliye/yevmiyeyi okur. Yalnızca GET - yazma yine o
     * verinin kendi ekranının buton iznini ister.
     */
    private static final Map<String, List<String>> EXTRA_READERS = Map.ofEntries(
            Map.entry("HR.EMPLOYEES", List.of("HR.LEAVE_REQUESTS", "HR.GARNISHMENTS", "HR.ATTENDANCE", "HR.SEVERANCE",
                    "HR.PAYROLL", "ACCOUNTING.PAYROLL_ACCOUNT_MAPPINGS")),
            Map.entry("HR.PAYROLL", List.of("HR.ATTENDANCE")),
            Map.entry("FINANCE.MEAL_TICKET_PROVIDERS", List.of("FINANCE.MEAL_TICKET_RECONCILIATION")),
            Map.entry("ACCOUNTING.JOURNAL_ENTRIES", List.of("ACCOUNTING.TRANSACTIONS_REPORT", "SALES.MOVEMENTS_REPORT",
                    "PURCHASE.MOVEMENTS_REPORT")),
            Map.entry("SALES.INVOICES", List.of("SALES.MOVEMENTS_REPORT")),
            Map.entry("PURCHASE.INVOICES", List.of("PURCHASE.MOVEMENTS_REPORT")),
            Map.entry("SALES.DELIVERY_NOTES", List.of("SALES.MOVEMENTS_REPORT")),
            Map.entry("PURCHASE.DELIVERY_NOTES", List.of("PURCHASE.MOVEMENTS_REPORT")),
            Map.entry("SALES.RETURNS", List.of("SALES.INVOICES", "SALES.MOVEMENTS_REPORT")),
            Map.entry("PURCHASE.RETURNS", List.of("PURCHASE.INVOICES", "PURCHASE.MOVEMENTS_REPORT")),
            Map.entry("USERS.ROLES", List.of("USERS.LIST")));

    /** Katalog verisi (master_data_items) ekranları - yazma isteği kategori içerdiğinden hangisinin yazdığı ayırt edilemez. */
    private static final List<String> MASTER_DATA_PAGES = List.of(
            "ACCOUNTING.CURRENCIES", "ACCOUNTING.INVOICE_SCENARIOS", "ACCOUNTING.INVOICE_TYPES",
            "ACCOUNTING.PAYMENT_TYPES", "ACCOUNTING.TAX_OFFICES", "ACCOUNTING.VAT_RATES", "HR.DEPARTMENTS",
            "HR.EMPLOYMENT_TYPES", "HR.LEAVE_TYPES", "HR.TITLES");

    private static final Map<String, String> EXCEL_ENTITY_PAGES = Map.ofEntries(
            Map.entry("CUSTOMERS", "SALES.CUSTOMERS"),
            Map.entry("SUPPLIERS", "PURCHASE.SUPPLIERS"),
            Map.entry("PRODUCTS", "INVENTORY.PRODUCTS"),
            Map.entry("WAREHOUSES", "INVENTORY.WAREHOUSES"),
            Map.entry("CATEGORIES", "INVENTORY.CATEGORIES"),
            Map.entry("CASH_BANK_ACCOUNTS", "FINANCE.ACCOUNTS"),
            Map.entry("DRIVERS", "HR.DRIVERS"),
            Map.entry("SALES_REPS", "SALES.REPS"),
            // Kurulum listeleri de kendi ekranının izniyle içe aktarılır (eskiden platform-only Kontrol Paneli'ne düşüyordu).
            Map.entry("CUSTOMER_GROUPS", "SALES.CUSTOMER_GROUPS"),
            Map.entry("SUPPLIER_GROUPS", "PURCHASE.SUPPLIER_GROUPS"),
            Map.entry("MD_CURRENCY", "ACCOUNTING.CURRENCIES"),
            Map.entry("MD_VAT_RATE", "ACCOUNTING.VAT_RATES"),
            Map.entry("MD_TAX_OFFICE", "ACCOUNTING.TAX_OFFICES"),
            Map.entry("MD_INVOICE_PROFILE", "ACCOUNTING.INVOICE_SCENARIOS"),
            Map.entry("MD_INVOICE_TYPE", "ACCOUNTING.INVOICE_TYPES"),
            Map.entry("MD_PAYMENT_TYPE", "ACCOUNTING.PAYMENT_TYPES"),
            Map.entry("MD_HR_DEPARTMENT", "HR.DEPARTMENTS"),
            Map.entry("MD_HR_JOB_TITLE", "HR.TITLES"),
            Map.entry("MD_HR_EMPLOYMENT_TYPE", "HR.EMPLOYMENT_TYPES"),
            Map.entry("MD_HR_LEAVE_TYPE", "HR.LEAVE_TYPES"),
            Map.entry("EMPLOYEES", "HR.EMPLOYEES"));

    private static final Pattern ID_SEGMENT = Pattern.compile(
            "\\d+|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|\\{[^}]+}");

    /** Sayfa API önekleri, uzundan kısaya. */
    private static final List<Map.Entry<String, Page>> PAGE_PREFIXES;

    static {
        List<Map.Entry<String, Page>> list = new ArrayList<>();
        for (Page p : PermissionCatalog.PAGES) {
            for (String api : p.apis()) {
                list.add(Map.entry(api, p));
            }
        }
        list.sort(Comparator.comparingInt((Map.Entry<String, Page> e) -> e.getKey().length()).reversed());
        PAGE_PREFIXES = List.copyOf(list);
    }

    public static Requirement resolve(String method, String uri) {
        return resolve(method, uri, Map.of());
    }

    /**
     * @param params yalnızca Excel uçlarının {@code entity} parametresi için kullanılır
     */
    public static Requirement resolve(String method, String uri, Map<String, String> params) {
        String m = method == null ? "GET" : method.toUpperCase(Locale.ROOT);
        String path = stripTrailingSlash(uri);

        if (startsWithAny(path, PUBLIC_PREFIXES) || !path.startsWith("/api/")) {
            return Requirement.open("kimliksiz uç");
        }
        if (startsWithAny(path, AUTHENTICATED_ANY_METHOD)) {
            return Requirement.authenticated("oturum açmış her kullanıcı");
        }
        boolean read = "GET".equals(m) || "HEAD".equals(m) || "OPTIONS".equals(m);
        if (read && startsWithAny(path, REFERENCE_GET)) {
            return Requirement.authenticated("referans veri okuması");
        }

        Optional<Requirement> shared = sharedEndpoint(m, path, params);
        if (shared.isPresent()) {
            return shared.get();
        }

        for (Map.Entry<String, Page> e : PAGE_PREFIXES) {
            if (matchesPrefix(path, e.getKey())) {
                Page page = e.getValue();
                String key = keyFor(page, m, path.substring(e.getKey().length()));
                return Requirement.anyOf(withReaders(List.of(key), page, key), page.label());
            }
        }
        return Requirement.adminOnly("katalogda tanımsız uç");
    }

    // ─────────────────────────── paylaşılan uçlar ───────────────────────────

    private static Optional<Requirement> sharedEndpoint(String m, String path, Map<String, String> params) {
        if (matchesPrefix(path, "/api/delivery-notes")) {
            return Optional.of(anyOfPages(m, path, "/api/delivery-notes", "SALES.DELIVERY_NOTES",
                    "PURCHASE.DELIVERY_NOTES"));
        }
        if (matchesPrefix(path, "/api/returns")) {
            return Optional.of(anyOfPages(m, path, "/api/returns", "SALES.RETURNS", "PURCHASE.RETURNS"));
        }
        // POS terminali ilk açılışta "PERAKENDE MÜŞTERİ" carisini, e-Arşiv satışında hızlı müşteriyi kendisi açar.
        if ("POST".equals(m) && path.equals("/api/sales/customers")) {
            return Optional.of(Requirement.anyOf(List.of("SALES.CUSTOMERS.CREATE", "SALES.POS_TERMINAL.CREATE"),
                    "Müşteri ekleme"));
        }
        // POS: satış fişi terminalden oluşturulur/iptal edilir; vardiya hem terminalde hem operasyon ekranında.
        if (matchesPrefix(path, "/api/sales/pos-receipts")) {
            String rest = path.substring("/api/sales/pos-receipts".length());
            if ("POST".equals(m) && rest.isEmpty()) {
                return Optional.of(Requirement.anyOf(List.of("SALES.POS_TERMINAL.CREATE"), "POS Terminali"));
            }
            if ("POST".equals(m) && rest.endsWith("/cancel")) {
                return Optional.of(Requirement.anyOf(List.of("SALES.POS_TERMINAL.CANCEL", "SALES.POS_OPERATIONS.CANCEL"),
                        "POS"));
            }
            return Optional.empty();
        }
        if (matchesPrefix(path, "/api/pos/shifts") || matchesPrefix(path, "/api/pos/registers") && "GET".equals(m)) {
            return Optional.of("GET".equals(m)
                    ? Requirement.anyOf(List.of("SALES.POS_TERMINAL", "SALES.POS_OPERATIONS"), "POS")
                    : Requirement.anyOf(List.of("SALES.POS_TERMINAL.CREATE", "SALES.POS_OPERATIONS.POST"), "POS"));
        }
        // e-Belge görüntüleme: ilgili belge ekranlarından herhangi birini görebilen.
        if (matchesPrefix(path, "/api/e-documents")) {
            return Optional.of(Requirement.anyOf(List.of("SALES.INVOICES", "PURCHASE.INVOICES", "SALES.DELIVERY_NOTES",
                    "PURCHASE.DELIVERY_NOTES", "ACCOUNTING.PROFESSIONAL_RECEIPTS", "PURCHASE.INBOUND_EDOCUMENTS"),
                    "e-Belge görüntüleme"));
        }
        // Katalog verisi yazımı (para birimi, KDV oranı, vergi dairesi, departman...).
        if (matchesPrefix(path, "/api/master-data")) {
            Action a = "POST".equals(m) ? Action.CREATE : "DELETE".equals(m) ? Action.DELETE : Action.UPDATE;
            return Optional.of(Requirement.anyOf(
                    MASTER_DATA_PAGES.stream().map(k -> k + "." + a.name()).toList(), "Tanımlamalar"));
        }
        // Cari adres/iletişim/banka bilgisi - müşteri ya da tedarikçi kartının parçası.
        if (path.startsWith("/api/party-")) {
            return Optional.of(Requirement.anyOf(List.of("SALES.CUSTOMERS.CREATE", "SALES.CUSTOMERS.UPDATE",
                    "PURCHASE.SUPPLIERS.CREATE", "PURCHASE.SUPPLIERS.UPDATE"), "Cari kartı"));
        }
        // Şifre politikası (SEC_*) Güvenlik Ayarları ekranından; sır/hesap kodu/vergi dilimi gibi hassas parametreler
        // ayrı bir yetki ister (test.md SEC-02); diğer parametreler Kontrol Paneli'nden yazılır.
        if (matchesPrefix(path, "/api/settings/parameters")) {
            String key = path.substring("/api/settings/parameters".length()).replaceFirst("^/", "").split("/")[0]
                    .toUpperCase(Locale.ROOT);
            if (key.startsWith("SEC_")) {
                return Optional.of(Requirement.anyOf(List.of("USERS.SECURITY_SETTINGS.EDIT"), "Güvenlik Ayarları"));
            }
            if (isSensitiveParameter(key)) {
                return Optional.of(Requirement.anyOf(List.of("SYSTEM.SENSITIVE_PARAMETERS"), "Hassas parametre"));
            }
            return Optional.of(Requirement.anyOf(List.of("SYSTEM.CONTROL_PANEL.EDIT"), "Kontrol Paneli"));
        }
        // Excel içe/dışa aktarma - hangi ekranın verisi olduğu 'entity' parametresinde.
        if (matchesPrefix(path, "/api/settings/excel")) {
            String rest = path.substring("/api/settings/excel".length());
            if (rest.startsWith("/company-setup")) {
                return Optional.of(Requirement.anyOf(List.of("SYSTEM.CONTROL_PANEL.IMPORT"), "Şirket kurulum aktarımı"));
            }
            String entity = params.getOrDefault("entity", "").toUpperCase(Locale.ROOT);
            Page page = PermissionCatalog.page(EXCEL_ENTITY_PAGES.getOrDefault(entity, "SYSTEM.CONTROL_PANEL"))
                    .orElseThrow();
            Action a = rest.startsWith("/import") ? Action.IMPORT : rest.startsWith("/export") ? Action.EXPORT : null;
            String key = a == null ? page.key()
                    : page.has(a) ? page.actionKey(a)
                    : page.has(Action.CREATE) && a == Action.IMPORT ? page.actionKey(Action.CREATE)
                    : page.key();
            return Optional.of(Requirement.anyOf(List.of(key), page.label()));
        }
        if (matchesPrefix(path, "/api/company") && !"GET".equals(m)) {
            return Optional.of(Requirement.anyOf(List.of("SYSTEM.COMPANY_PROFILE.EDIT"), "Şirket Profili"));
        }
        return Optional.empty();
    }

    /** Görüntüleme isteğinde (anahtar = ekranın kendisi) veriyi okumaya izinli diğer ekranları ekler. */
    private static List<String> withReaders(List<String> keys, Page page, String resolvedKey) {
        if (!resolvedKey.equals(page.key()) || !EXTRA_READERS.containsKey(page.key())) {
            return keys;
        }
        List<String> out = new ArrayList<>(keys);
        out.addAll(EXTRA_READERS.get(page.key()));
        return out;
    }

    /** test.md SEC-02 - eski RbacGuardInterceptor#resolveLevel'in APPROVE isteyen parametre kalıpları. */
    static boolean isSensitiveParameter(String key) {
        return key.contains("PASSWORD") || key.endsWith("_SECRET") || key.endsWith("_API_KEY") || key.endsWith("_TOKEN")
                || key.endsWith("_ACCOUNT") || key.contains("TAX_BRACKET") || key.contains("VAT_SUBACCOUNT");
    }

    private static Requirement anyOfPages(String m, String path, String prefix, String... pageKeys) {
        String rest = path.substring(prefix.length());
        List<String> keys = new ArrayList<>();
        String label = null;
        for (String pk : pageKeys) {
            Page p = PermissionCatalog.page(pk).orElseThrow();
            String key = keyFor(p, m, rest);
            for (String k : withReaders(List.of(key), p, key)) {
                if (!keys.contains(k)) {
                    keys.add(k);
                }
            }
            label = label == null ? p.label() : label + " / " + p.label();
        }
        return Requirement.anyOf(keys, label);
    }

    // ─────────────────────────── işlem çözümü ───────────────────────────

    /** Sayfa + HTTP metodu + önekten sonraki yol → gereken izin anahtarı. */
    static String keyFor(Page page, String method, String rest) {
        Action action = actionFor(method, rest);
        // Buton tanımlamayan ekranlar (e-Defter) işlemlerini controller içinde özel yetkiyle (EDEFTER.SIGN vb.)
        // kontrol eder - burada ekranı görebilmek yeterlidir.
        if (action == null || page.actions().isEmpty()) {
            return page.key();
        }
        if (page.has(action)) {
            return page.actionKey(action);
        }
        // Sayfa bu işlemi ayrı bir buton olarak tanımlamıyorsa genel yazma iznine düşer.
        for (Action fallback : List.of(Action.UPDATE, Action.EDIT, Action.CREATE)) {
            if (page.has(fallback)) {
                return page.actionKey(fallback);
            }
        }
        // Salt görüntüleme ekranında yazma uç yoksa yalnızca modül/yönetici (coverage testi yakalar).
        return page.actionKey(action);
    }

    /** null = görüntüleme. */
    static Action actionFor(String method, String rest) {
        String m = method.toUpperCase(Locale.ROOT);
        String[] segs = rest.replaceFirst("^/", "").split("/");
        String last = segs.length == 0 ? "" : segs[segs.length - 1];
        String prev = segs.length > 1 ? segs[segs.length - 2] : "";

        if ("GET".equals(m) || "HEAD".equals(m)) {
            return "export".equals(last) ? Action.EXPORT : null;
        }
        Action verb = verb(last, prev);
        if (verb != null) {
            return verb;
        }
        if ("simulate".equals(last) || "preview".equals(last) || "parse".equals(last)) {
            return null;
        }
        if ("DELETE".equals(m)) {
            return Action.DELETE;
        }
        // Toplu işlemler (bulk/deactivate, bulk/assign-role, bulk/payment...) mevcut kayıtları değiştirir.
        if (java.util.Arrays.asList(segs).contains("bulk")) {
            return Action.UPDATE;
        }
        if ("POST".equals(m)) {
            boolean hasId = false;
            for (String s : segs) {
                if (ID_SEGMENT.matcher(s).matches()) {
                    hasId = true;
                    break;
                }
            }
            return hasId ? Action.UPDATE : Action.CREATE;
        }
        return Action.UPDATE;
    }

    private static Action verb(String last, String prev) {
        if ("efatura".equals(prev)) {
            return Action.SEND_GIB; // gelen e-faturayı kabul/ret - GİB yanıtı
        }
        return switch (last) {
            case "approve", "reject-approval", "complete", "dispatch", "close", "lock", "reopen" -> Action.APPROVE;
            case "cancel", "cancel-before-gib" -> Action.CANCEL;
            case "send-to-gib", "sorgula", "gib-status", "receipt-response", "buyer-quantities" -> Action.SEND_GIB;
            case "send", "send-email" -> Action.SEND;
            case "submit", "submit-for-approval", "revert-to-draft" -> Action.SUBMIT;
            case "accept" -> Action.ACCEPT;
            case "reject" -> Action.REJECT;
            case "post", "post-to-finance", "reflect", "transfer-result", "depreciation-run", "dispose", "revalue",
                    "settle", "day-end" -> Action.POST;
            case "reverse" -> Action.REVERSE;
            case "convert-to-order", "merge-to-order" -> Action.CONVERT_ORDER;
            case "convert-to-delivery-note", "merge-to-delivery-note" -> Action.CONVERT_DESPATCH;
            case "convert-to-invoice", "merge-to-invoice", "convert-to-sales-invoice", "convert-to-purchase-invoice" ->
                    Action.CONVERT_INVOICE;
            case "invite", "reinvite" -> Action.INVITE;
            case "force-logout" -> Action.FORCE_LOGOUT;
            case "import" -> Action.IMPORT;
            case "reset" -> Action.DELETE;
            default -> null;
        };
    }

    // ─────────────────────────── yardımcılar ───────────────────────────

    static boolean matchesPrefix(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    private static boolean startsWithAny(String path, List<String> prefixes) {
        for (String p : prefixes) {
            if (p.endsWith("/") ? path.startsWith(p) : matchesPrefix(path, p)) {
                return true;
            }
        }
        return false;
    }

    private static String stripTrailingSlash(String uri) {
        if (uri == null || uri.isEmpty()) {
            return "/";
        }
        return uri.length() > 1 && uri.endsWith("/") ? uri.substring(0, uri.length() - 1) : uri;
    }
}
