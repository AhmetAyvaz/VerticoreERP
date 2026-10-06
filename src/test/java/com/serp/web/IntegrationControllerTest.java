package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.integration.IntegrationConfigService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. "Integration Hub" - polimorfik entegrasyon CRUD + kimlik bilgisi at-rest şifreleme + context çözümü. */
@SpringBootTest
@Transactional
class IntegrationControllerTest {

    private static final Long COMPANY = 1L;

    @Autowired IntegrationController controller;
    @Autowired IntegrationConfigService configService;
    @Autowired com.serp.repository.IntegrationConfigRepository repo;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void auth() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @Test
    void providers_listAllCategories_withDynamicSchema() {
        var provs = controller.providers();
        assertThat(provs).extracting(IntegrationController.ProviderDto::category).contains(
                "E_TRANSFORMATION", "PAYMENT_GATEWAY", "BANK_STATEMENT", "POS_DEVICE");
        var edonusum = provs.stream().filter(p -> p.providerCode().equals("GENERIC")).findFirst().orElseThrow();
        assertThat(edonusum.wired()).isTrue();
        assertThat(edonusum.fields()).extracting(IntegrationController.ProviderFieldDto::key).contains("baseUrl", "apiKey");
        var iyzico = provs.stream().filter(p -> p.providerCode().equals("IYZICO")).findFirst().orElseThrow();
        assertThat(iyzico.wired()).isTrue();
        // bkz. Faz S - iyzico gerçek handler: anahtarlar şifreli alan, adres isteğe bağlı (Test Modu'na göre sandbox/canlı)
        assertThat(iyzico.fields().stream().filter(f -> f.key().equals("secretKey")).findFirst().orElseThrow().secret()).isTrue();
        assertThat(iyzico.fields().stream().filter(f -> f.key().equals("baseUrl")).findFirst().orElseThrow().required()).isFalse();

        // bkz. Integration Hub - Uyumsoft gerçek handler (SOAP)
        var uyumsoft = provs.stream().filter(p -> p.providerCode().equals("UYUMSOFT")).findFirst().orElseThrow();
        assertThat(uyumsoft.category()).isEqualTo("E_TRANSFORMATION");
        assertThat(uyumsoft.wired()).isTrue();
        assertThat(uyumsoft.fields()).extracting(IntegrationController.ProviderFieldDto::key)
                .contains("baseUrl", "username", "password", "basicIntegrationPath", "eArchivePath");
        assertThat(uyumsoft.fields().stream().filter(f -> f.key().equals("password")).findFirst().orElseThrow().secret())
                .isTrue();
    }

    /** bkz. kullanıcı bulgusu (V232) - V147'nin her şirket için OLUŞTURDUĞU, hiçbir zaman
     * gerçekten doldurulmamış "hayalet" GENERIC satırı (baseUrl boş) artık V232 ile temizlendi
     * ve bir daha OLUŞMAZ (bkz. IntegrationsSettingsPage#isReallyConfigured - UI'da da hiç
     * gösterilmez). Bu test artık "boş satır her zaman vardır"ı DEĞİL, gerçek (zorunlu alanı
     * dolu) bir yapılandırma oluşturulunca kategori sorgusunun onu döndürdüğünü doğrular. */
    @Test
    void eDonusumCategory_hasAtLeastOneConfig_afterRealConfigCreated() {
        auth();
        assertThat(repo.findByCompanyIdAndCategory(COMPANY, IntegrationCategory.E_TRANSFORMATION)).isEmpty();

        var req = new com.serp.web.dto.IntegrationConfigDto();
        req.setProviderCode("GENERIC");
        req.setName("e-Dönüşüm Entegratörü " + System.nanoTime());
        req.setActive(true);
        req.setValues(Map.of("baseUrl", "https://entegrator.ornek.com/api/v1"));
        controller.create(req);

        assertThat(repo.findByCompanyIdAndCategory(COMPANY, IntegrationCategory.E_TRANSFORMATION)).isNotEmpty();
    }

    @Test
    void create_encryptsSecretAtRest_andMasksInDto() {
        auth();
        var req = new com.serp.web.dto.IntegrationConfigDto();
        req.setProviderCode("IYZICO");
        req.setName("Test iyzico " + System.nanoTime());
        req.setActive(true);
        req.setTestMode(true);
        req.setValues(Map.of("baseUrl", "https://api.iyzipay.com", "apiKey", "sandbox-KEY-123", "secretKey", "sandbox-SECRET-456"));
        var created = controller.create(req).getBody();
        assertThat(created).isNotNull();

        // DB'de credentials_json şifreli (gcm:) + düz sır görünmüyor
        var row = repo.findById(created.getId()).orElseThrow();
        assertThat(row.getCredentialsJson()).startsWith(com.serp.security.SecretCrypto.PREFIX);
        assertThat(row.getCredentialsJson()).doesNotContain("sandbox-SECRET-456");
        assertThat(row.getSettingsJson()).contains("api.iyzipay.com");

        // DTO'da sırlar maskeli, ayarlar açık
        assertThat(created.getValues().get("apiKey")).isEqualTo("***");
        assertThat(created.getValues().get("baseUrl")).isEqualTo("https://api.iyzipay.com");

        // context çözümünde sırlar decrypt
        var ctx = configService.resolveById(COMPANY, created.getId()).orElseThrow();
        assertThat(ctx.get("secretKey")).isEqualTo("sandbox-SECRET-456");
    }

    @Test
    void update_maskEcho_keepsExistingSecret() {
        auth();
        var req = new com.serp.web.dto.IntegrationConfigDto();
        req.setProviderCode("IYZICO");
        req.setName("IY " + System.nanoTime());
        req.setActive(false);
        req.setValues(Map.of("baseUrl", "https://sandbox.example.com", "apiKey", "K1", "secretKey", "S1"));
        var created = controller.create(req).getBody();

        var upd = new com.serp.web.dto.IntegrationConfigDto();
        upd.setActive(true);
        upd.setValues(Map.of("baseUrl", "https://sandbox2.example.com", "apiKey", "***", "secretKey", "***"));
        upd.setVersion(created.getVersion());
        controller.update(created.getId(), upd);

        var ctx = configService.resolveById(COMPANY, created.getId()).orElseThrow();
        assertThat(ctx.get("apiKey")).isEqualTo("K1");     // maske geri geldi → korundu
        assertThat(ctx.get("secretKey")).isEqualTo("S1");
        assertThat(ctx.get("baseUrl")).isEqualTo("https://sandbox2.example.com"); // düz alan güncellendi
    }

    @Test
    void healthCheck_notWiredProviderWithNoNetwork_recordsStatus() {
        auth();
        var req = new com.serp.web.dto.IntegrationConfigDto();
        req.setProviderCode("OKC_GENERIC");
        req.setName("OKC " + System.nanoTime());
        req.setActive(true);
        req.setValues(Map.of("host", "127.0.0.1", "port", "1", "terminalId", "T1"));
        var created = controller.create(req).getBody();

        // OKC_GENERIC handler yok → "UNKNOWN"
        var res = controller.healthCheck(created.getId());
        assertThat(res.get("status")).isEqualTo("UNKNOWN");
    }
}
