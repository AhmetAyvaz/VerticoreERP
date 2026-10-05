package com.serp.service.integration.handler;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationFormField;
import com.serp.service.integration.IntegrationProviderDefinition;
import com.serp.service.integration.IntegrationProviderHandler;
import com.serp.service.integration.IntegrationResult;
import com.serp.service.payment.IyzicoClient;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.1 - iyzico Sanal POS. Kurum anahtarlarını Entegrasyonlar
 * ekranından girer (şifreli saklanır, koda gömülmez); bağlantı testi imzalı gerçek bir iyzico çağrısıdır.
 * Kartlı ödeme (Checkout Form) vitrinde bağlıdır (S5c); iade ve webhook S7'de eklenecek.
 */
@Component
public class IyzicoIntegrationHandler implements IntegrationProviderHandler {

    private static final IntegrationProviderDefinition DEF = new IntegrationProviderDefinition(
            IyzicoClient.PROVIDER_CODE, IntegrationCategory.PAYMENT_GATEWAY, "iyzico",
            "iyzico Sanal POS - REST API (IYZWSv2 / HMAC-SHA256 imza). Test Modu açıkken sandbox "
                    + "(sandbox-api.iyzipay.com, 'sandbox-' önekli anahtarlar; sandbox-merchant.iyzipay.com'dan ücretsiz "
                    + "kayıt), kapalıyken canlı (api.iyzipay.com) kullanılır. Anahtarlar: iyzico paneli > Ayarlar > İşyeri Ayarları.",
            List.of(
                    new IntegrationFormField("baseUrl", "API Adresi (boş = Test Modu'na göre sandbox/canlı)",
                            "url", false, false, "", IyzicoClient.SANDBOX_URL),
                    IntegrationFormField.secret("apiKey", "API Key", true),
                    IntegrationFormField.secret("secretKey", "Secret Key", true),
                    IntegrationFormField.number("timeoutMs", "Zaman Aşımı (ms)", "30000")),
            true,   // supportsHealthCheck
            true);  // wired: Checkout Form akışı vitrinde bağlı (StorePaymentService); iade/webhook S7'de

    private final IyzicoClient client;

    public IyzicoIntegrationHandler(IyzicoClient client) {
        this.client = client;
    }

    @Override
    public IntegrationProviderDefinition definition() {
        return DEF;
    }

    @Override
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        return client.healthCheck(ctx);
    }
}
