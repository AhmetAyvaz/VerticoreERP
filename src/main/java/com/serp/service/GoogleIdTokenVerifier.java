package com.serp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S3d. Google "ID token" doğrulayıcısı (Google ile giriş). Dış kütüphane yoktur; RS256 imzası
 * Google'ın yayımladığı JWKS ile, JDK'nın kendi {@link Signature}'ı ile doğrulanır.
 *
 * <p>Katı kurallar: yalnızca {@code alg=RS256} (alg=none / HS256 "algoritma karıştırma" saldırısı reddedilir); anahtar yalnızca JWKS'teki {@code kid}'den
 * gelir; {@code iss} Google olmalı; {@code aud} bu vitrinin istemci kimliği olmalı; süresi dolmamış; e-posta Google tarafından doğrulanmış olmalı.
 * JWKS adresi yapılandırmadır (kullanıcı girdisi değildir → SSRF yok). Bilinmeyen {@code kid} için JWKS en çok dakikada bir yenilenir.
 */
@Component
public class GoogleIdTokenVerifier {

    public record Identity(String subject, String email, String name) {}

    private static final Logger log = LoggerFactory.getLogger(GoogleIdTokenVerifier.class);
    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");
    private static final long SKEW_SECONDS = 60;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String FAIL = "Google doğrulaması başarısız oldu.";

    private final String jwksUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final Map<String, PublicKey> keys = new HashMap<>();
    private Instant lastFetch = Instant.EPOCH;

    public GoogleIdTokenVerifier(@Value("${serp.storefront.google-jwks-url:https://www.googleapis.com/oauth2/v3/certs}") String jwksUrl) {
        this.jwksUrl = jwksUrl;
    }

    public Identity verify(String idToken, String expectedAudience) {
        if (idToken == null || expectedAudience == null || expectedAudience.isBlank()) {
            throw new BusinessRuleViolationException(FAIL);
        }
        String[] parts = idToken.split("\\.");
        if (parts.length != 3) {
            throw new BusinessRuleViolationException(FAIL);
        }
        try {
            JsonNode header = JSON.readTree(b64(parts[0]));
            if (!"RS256".equals(header.path("alg").asText())) {
                throw new BusinessRuleViolationException(FAIL);
            }
            PublicKey key = key(header.path("kid").asText(""));
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initVerify(key);
            sig.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!sig.verify(Base64.getUrlDecoder().decode(parts[2]))) {
                throw new BusinessRuleViolationException(FAIL);
            }
            JsonNode claims = JSON.readTree(b64(parts[1]));
            if (!ISSUERS.contains(claims.path("iss").asText())) {
                throw new BusinessRuleViolationException(FAIL);
            }
            JsonNode aud = claims.path("aud");
            boolean audOk = aud.isArray() ? streamContains(aud, expectedAudience) : expectedAudience.equals(aud.asText());
            if (!audOk || claims.path("exp").asLong(0) + SKEW_SECONDS < Instant.now().getEpochSecond()) {
                throw new BusinessRuleViolationException(FAIL);
            }
            String email = claims.path("email").asText("");
            boolean verified = claims.path("email_verified").asBoolean(false) || "true".equals(claims.path("email_verified").asText());
            String sub = claims.path("sub").asText("");
            if (email.isBlank() || sub.isBlank() || !verified) {
                throw new BusinessRuleViolationException(FAIL);
            }
            return new Identity(sub, email, claims.path("name").asText(null));
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Google ID token doğrulanamadı: {}", e.toString());
            throw new BusinessRuleViolationException(FAIL);
        }
    }

    private static boolean streamContains(JsonNode array, String value) {
        for (JsonNode n : array) {
            if (value.equals(n.asText())) {
                return true;
            }
        }
        return false;
    }

    private static byte[] b64(String s) {
        return Base64.getUrlDecoder().decode(s);
    }

    private synchronized PublicKey key(String kid) throws Exception {
        PublicKey k = keys.get(kid);
        if (k == null && lastFetch.plusSeconds(60).isBefore(Instant.now())) {
            refresh();
            k = keys.get(kid);
        }
        if (k == null) {
            throw new BusinessRuleViolationException(FAIL);
        }
        return k;
    }

    private void refresh() throws Exception {
        lastFetch = Instant.now();
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(jwksUrl)).timeout(Duration.ofSeconds(3)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) {
            throw new BusinessRuleViolationException(FAIL);
        }
        Map<String, PublicKey> fresh = new HashMap<>();
        for (JsonNode jwk : JSON.readTree(r.body()).path("keys")) {
            if ("RSA".equals(jwk.path("kty").asText()) && jwk.has("kid")) {
                BigInteger n = new BigInteger(1, Base64.getUrlDecoder().decode(jwk.path("n").asText()));
                BigInteger e = new BigInteger(1, Base64.getUrlDecoder().decode(jwk.path("e").asText()));
                fresh.put(jwk.path("kid").asText(), KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n, e)));
            }
        }
        keys.clear();
        keys.putAll(fresh);
    }
}
