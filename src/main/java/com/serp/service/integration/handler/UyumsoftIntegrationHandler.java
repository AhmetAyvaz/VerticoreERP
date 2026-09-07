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
            "Uyumsoft e-Fatura / e-Arşiv / e-İrsaliye - SOAP (WCF BasicHttpBinding). Belge tipine göre "
                    + "endpoint: e-Fatura & e-Arşiv → /Services/Integration (SendInvoice), e-İrsaliye → "
                    + "/Services/DespatchIntegration (SendDespatch). Test host'u: efatura-test.uyumsoft.com.tr. "
                    + "UBL-TR belge ZIP+Base64; kimlik doğrulama WS-Security UsernameToken (kullanıcı adı / şifre).",
            List.of(
                    IntegrationFormField.url("baseUrl", "Taban Adres",
                            true, UyumsoftEInvoiceClient.DEFAULT_BASE_URL),
                    IntegrationFormField.text("username", "Kullanıcı Adı", true),
                    IntegrationFormField.secret("password", "Şifre", true),
                    IntegrationFormField.number("timeoutMs", "Zaman Aşımı (ms)", "30000"),
                    new IntegrationFormField("basicIntegrationPath", "e-Fatura/e-Arşiv Servis Yolu",
                            "text", false, false, UyumsoftEInvoiceClient.DEFAULT_BASIC_PATH, null),
                    new IntegrationFormField("eArchivePath", "e-Arşiv Servis Yolu",
                            "text", false, false, UyumsoftEInvoiceClient.DEFAULT_EARCHIVE_PATH, null),
                    new IntegrationFormField("eDespatchPath", "e-İrsaliye Servis Yolu",
                            "text", false, false, UyumsoftEInvoiceClient.DEFAULT_DESPATCH_PATH, null),
                    new IntegrationFormField("eSmmPath", "e-SMM/e-Müstahsil Servis Yolu (opsiyonel)",
                            "text", false, false, "", "/Services/ESmmIntegration"),
                    new IntegrationFormField("eSmmOperation", "e-SMM/e-Müstahsil Operasyonu (opsiyonel)",
                            "text", false, false, "", "SendSmm"),
                    new IntegrationFormField("queryOperation", "Durum Sorgu Operasyonu",
                            "text", false, false, "GetOutboxInvoiceStatusWithLogs", null),
                    new IntegrationFormField("officialOutputOperation", "Resmi Çıktı (imzalı XML/HTML) Operasyonu",
                            "text", false, false, "GetXsltView", null)),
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
