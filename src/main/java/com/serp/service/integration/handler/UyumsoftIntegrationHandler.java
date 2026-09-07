package com.serp.service.integration.handler;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.einvoice.UyumsoftEInvoiceClient;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationFormField;
import com.serp.service.integration.IntegrationProviderDefinition;
import com.serp.service.integration.IntegrationProviderHandler;
import com.serp.service.integration.IntegrationResult;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" - Uyumsoft e-Fatura/e-İrsaliye BasicIntegration SOAP entegratörü.
 * GERÇEK: {@code EInvoiceIntegratorClient} aktif E_TRANSFORMATION yapılandırmasının provider'ı
 * {@code UYUMSOFT} ise belge gönderimini/sorgulamasını {@link UyumsoftEInvoiceClient}'a (SOAP)
 * yönlendirir; bu handler'ın görevi bağlantı + kimlik testidir.
 */
@Component
public class UyumsoftIntegrationHandler implements IntegrationProviderHandler {

    private static final IntegrationProviderDefinition DEF = new IntegrationProviderDefinition(
            UyumsoftEInvoiceClient.PROVIDER_CODE, IntegrationCategory.E_TRANSFORMATION, "Uyumsoft",
            "Uyumsoft e-Fatura/e-İrsaliye - BasicIntegration SOAP servisi. UBL-TR belge GZIP+Base64 ile "
                    + "gönderilir; kimlik doğrulama WS-Security UsernameToken (kullanıcı adı / şifre).",
            List.of(
                    IntegrationFormField.url("serviceUrl", "Servis Adresi",
                            true, UyumsoftEInvoiceClient.DEFAULT_TEST_URL),
                    IntegrationFormField.text("username", "Kullanıcı Adı", true),
                    IntegrationFormField.secret("password", "Şifre", true),
                    IntegrationFormField.number("timeoutMs", "Zaman Aşımı (ms)", "30000")),
            true,   // supportsHealthCheck
            true);  // wired

    private static final Set<String> ACTIONS = Set.of("SEND_INVOICE", "QUERY_STATUS");

    private final UyumsoftEInvoiceClient client;

    public UyumsoftIntegrationHandler(UyumsoftEInvoiceClient client) {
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

    @Override
    public boolean supportsAction(String actionName) {
        return ACTIONS.contains(actionName);
    }
}
