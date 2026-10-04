package com.serp.service.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationResult;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** bkz. docs/VITRIN_TASARIM_BELGESI.md §6.1 - iyzico IYZWSv2 imzası ve bağlantı testi (yerel sahte sunucu; gerçek ağ YOK). */
class IyzicoClientTest {

    private static final String API_KEY = "sandbox-test-api-key";
    private static final String SECRET = "sandbox-test-secret";

    private HttpServer server;
    private final IyzicoClient client = new IyzicoClient();

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private IntegrationContext ctx(boolean testMode, String baseUrl, String apiKey, String secret) {
        Map<String, String> v = new HashMap<>();
        v.put("baseUrl", baseUrl);
        v.put("apiKey", apiKey);
        v.put("secretKey", secret);
        v.put("timeoutMs", "3000");
        return new IntegrationContext(1L, 1L, IntegrationCategory.PAYMENT_GATEWAY, "IYZICO", testMode, v);
    }

    /** İmzayı sunucu tarafında doğrulayan sahte iyzico; yanıt gövdesi/durumu parametre. */
    private String startServer(String responseJson, AtomicReference<String[]> seen) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/payment/bin/check", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String rnd = ex.getRequestHeaders().getFirst("x-iyzi-rnd");
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            seen.set(new String[] {ex.getRequestMethod(), rnd, auth, body});
            byte[] out = responseJson.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void authorization_isIyzwsV2_withHmacHexSignatureOverRandomPathBody() {
        String header = IyzicoClient.authorization("API", "SECRET", "RND", "/payment/bin/check", "{\"binNumber\":\"589004\"}");
        assertThat(header).startsWith("IYZWSv2 ");
        String raw = new String(Base64.getDecoder().decode(header.substring("IYZWSv2 ".length())), StandardCharsets.UTF_8);
        String expectedSig = IyzicoClient.hmacSha256Hex("SECRET", "RND/payment/bin/check{\"binNumber\":\"589004\"}");
        assertThat(raw).isEqualTo("apiKey:API&randomKey:RND&signature:" + expectedSig);
        assertThat(expectedSig).matches("[0-9a-f]{64}");
    }

    @Test
    void healthCheck_success_sendsSignedPostAndReturnsHealthy() throws Exception {
        var seen = new AtomicReference<String[]>();
        String url = startServer("{\"status\":\"success\",\"binNumber\":\"589004\"}", seen);

        IntegrationResult r = client.healthCheck(ctx(true, url, API_KEY, SECRET));

        assertThat(r.status()).isEqualTo("HEALTHY");
        String[] req = seen.get();
        assertThat(req[0]).isEqualTo("POST");
        String raw = new String(Base64.getDecoder().decode(req[2].substring("IYZWSv2 ".length())), StandardCharsets.UTF_8);
        assertThat(raw).startsWith("apiKey:" + API_KEY + "&randomKey:" + req[1] + "&signature:");
        assertThat(raw).endsWith(IyzicoClient.hmacSha256Hex(SECRET, req[1] + "/payment/bin/check" + req[3]));
    }

    @Test
    void healthCheck_authFailureCode_mapsToAuthError_withoutLeakingSecret() throws Exception {
        String url = startServer("{\"status\":\"failure\",\"errorCode\":\"1000\",\"errorMessage\":\"Geçersiz imza\"}",
                new AtomicReference<>());

        IntegrationResult r = client.healthCheck(ctx(true, url, API_KEY, SECRET));

        assertThat(r.status()).isEqualTo("AUTH_ERROR");
        assertThat(r.errorMessage()).contains("1000").doesNotContain(SECRET);
    }

    @Test
    void healthCheck_otherFailure_isFailed() throws Exception {
        String url = startServer("{\"status\":\"failure\",\"errorCode\":\"11\",\"errorMessage\":\"Geçersiz istek\"}",
                new AtomicReference<>());

        assertThat(client.healthCheck(ctx(true, url, API_KEY, SECRET)).status()).isEqualTo("FAILED");
    }

    @Test
    void healthCheck_missingKeys_notConfigured_andNoNetwork() {
        assertThat(client.healthCheck(ctx(true, "", "", "")).status()).isEqualTo("NOT_CONFIGURED");
    }

    @Test
    void healthCheck_testModeWithLiveKey_orLiveWithSandboxKey_isNotConfigured_beforeAnyNetworkCall() {
        assertThat(client.healthCheck(ctx(true, "", "live-key", SECRET)).status()).isEqualTo("NOT_CONFIGURED");
        assertThat(client.healthCheck(ctx(false, "", API_KEY, SECRET)).status()).isEqualTo("NOT_CONFIGURED");
    }

    @Test
    void baseUrl_blank_followsTestMode_customWins() {
        assertThat(IyzicoClient.baseUrl(ctx(true, "", API_KEY, SECRET))).isEqualTo(IyzicoClient.SANDBOX_URL);
        assertThat(IyzicoClient.baseUrl(ctx(false, "", "k", SECRET))).isEqualTo(IyzicoClient.LIVE_URL);
        assertThat(IyzicoClient.baseUrl(ctx(false, "https://x.example/", "k", SECRET))).isEqualTo("https://x.example");
    }

    @Test
    void healthCheck_connectionRefused_isUnreachable() {
        assertThat(client.healthCheck(ctx(true, "http://127.0.0.1:1", API_KEY, SECRET)).status()).isEqualTo("UNREACHABLE");
    }
}
