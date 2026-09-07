package com.serp.service.integration;

import static com.serp.domain.integration.IntegrationCategory.BANK_STATEMENT;
import static com.serp.domain.integration.IntegrationCategory.MARKETPLACE;
import static com.serp.domain.integration.IntegrationCategory.PAYMENT_GATEWAY;
import static com.serp.domain.integration.IntegrationCategory.POS_DEVICE;

import com.serp.domain.integration.IntegrationCategory;
import java.util.List;

/**
 * bkz. "Integration Hub" talimatı - handler'ı OLMAYAN sağlayıcıların form şemaları. Kullanıcı
 * bunları yapılandırabilir ve (varsa) health-check edebilir; downstream {@code execute()} henüz
 * bağlı değildir ({@code NOT_WIRED}). Gerçek Iyzico/banka/pazaryeri handler'ları sonraki fazlarda
 * eklendiğinde ilgili giriş buradan kaldırılıp {@code IntegrationProviderHandler} bean'ine taşınır.
 */
public final class SchemaOnlyProviders {

    private SchemaOnlyProviders() {}

    private static IntegrationProviderDefinition def(String code, IntegrationCategory cat, String name,
            String desc, boolean healthCheck, List<IntegrationFormField> fields) {
        return new IntegrationProviderDefinition(code, cat, name, desc, fields, healthCheck, false);
    }

    public static final List<IntegrationProviderDefinition> ALL = List.of(
        // ── Sanal POS / Ödeme ──
        def("IYZICO", PAYMENT_GATEWAY, "iyzico", "iyzico Sanal POS - REST API + HMAC imza.", true, List.of(
                IntegrationFormField.url("baseUrl", "API Adresi", true, "https://api.iyzipay.com"),
                IntegrationFormField.secret("apiKey", "API Key", true),
                IntegrationFormField.secret("secretKey", "Secret Key", true))),
        def("PAYTR", PAYMENT_GATEWAY, "PayTR", "PayTR Sanal POS - Merchant kimlik + salt.", true, List.of(
                IntegrationFormField.text("merchantId", "Merchant ID", true),
                IntegrationFormField.secret("merchantKey", "Merchant Key", true),
                IntegrationFormField.secret("merchantSalt", "Merchant Salt", true))),
        def("BANK_VPOS_GENERIC", PAYMENT_GATEWAY, "Banka Sanal POS (Genel)",
                "3D Secure destekli banka sanal POS (Garanti/İş/Akbank ...).", false, List.of(
                IntegrationFormField.url("gatewayUrl", "Gateway URL", true, null),
                IntegrationFormField.text("clientId", "Terminal / Client ID", true),
                IntegrationFormField.secret("storeKey", "Store Key (3D)", true))),

        // ── Açık Bankacılık / Hesap Hareketleri ──
        def("OPEN_BANKING_GENERIC", BANK_STATEMENT, "Açık Bankacılık (OAuth2)",
                "OAuth2 / mTLS ile hesap hareketleri çekme (BKM Açık Bankacılık).", true, List.of(
                IntegrationFormField.url("tokenUrl", "Token URL", true, null),
                IntegrationFormField.url("apiBaseUrl", "API Adresi", true, null),
                IntegrationFormField.text("clientId", "Client ID", true),
                IntegrationFormField.secret("clientSecret", "Client Secret", true),
                IntegrationFormField.number("syncIntervalMinutes", "Senkron Aralığı (dk)", "60"))),

        // ── ÖKC / Yazarkasa POS ──
        def("OKC_GENERIC", POS_DEVICE, "ÖKC / Yazarkasa (Genel)",
                "Yeni nesil ÖKC cihazı - TCP/Socket köprüsü üzerinden fiş bildirimi.", true, List.of(
                IntegrationFormField.text("host", "Cihaz IP / Host", true),
                IntegrationFormField.number("port", "Port", "8080"),
                IntegrationFormField.text("terminalId", "Terminal No", true))),

        // ── Pazaryeri ──
        def("TRENDYOL", MARKETPLACE, "Trendyol", "Trendyol Satıcı API - sipariş + stok senkronizasyonu.", true, List.of(
                IntegrationFormField.text("sellerId", "Satıcı ID", true),
                IntegrationFormField.secret("apiKey", "API Key", true),
                IntegrationFormField.secret("apiSecret", "API Secret", true))),
        def("HEPSIBURADA", MARKETPLACE, "Hepsiburada", "Hepsiburada Merchant API - sipariş + stok.", true, List.of(
                IntegrationFormField.text("merchantId", "Merchant ID", true),
                IntegrationFormField.text("username", "Kullanıcı Adı", true),
                IntegrationFormField.secret("password", "Şifre / API Secret", true)))
    );
}
