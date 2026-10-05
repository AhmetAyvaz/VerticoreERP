package com.serp.service.search;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.serp.service.BusinessRuleViolationException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * bkz. Faz S / S13. Typesense adaptörü ({@code serp.search.engine=typesense}). Adres ve API anahtarı ortamdan gelir ({@code SERP_SEARCH_TYPESENSE_URL}, {@code SERP_SEARCH_TYPESENSE_API_KEY});
 * koda/DB'ye yazılmaz, loglanmaz. Vitrin başına bir koleksiyon ({@code store_<vitrinId>}). Türkçe harfler indekste ve sorguda ASCII'ye katlanır (Çelik = celik), böylece yerel PostgreSQL
 * aramasıyla aynı davranır; Typesense'in yazım toleransı (2 hata) + önek eşleşmesi açıktır.
 *
 * <p>NOT: gerçek bir Typesense sunucusuyla henüz denenmedi (bu makinede çalıştırılamıyor); istek biçimi Typesense API'sine göre yazıldı ve sahte sunucuyla test edildi. İlk gerçek deneme
 * deneme ortamında yapılmalıdır. Hata durumunda katalog PostgreSQL aramasına düşer (mağaza durmaz).
 */
@Component
@ConditionalOnProperty(name = "serp.search.engine", havingValue = "typesense")
public class TypesenseSearchEngine implements StoreSearchEngine {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String FOLD_FROM = "ÇĞİIÖŞÜçğıöşü";
    private static final String FOLD_TO = "cgiiosucgiosu";

    private final String baseUrl;
    private final String apiKey;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final Set<Long> ensured = ConcurrentHashMap.newKeySet();

    public TypesenseSearchEngine(@Value("${serp.search.typesense.url:}") String baseUrl, @Value("${serp.search.typesense.api-key:}") String apiKey) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey;
        if (this.baseUrl.isBlank() || apiKey.isBlank()) {
            throw new IllegalStateException("serp.search.engine=typesense için SERP_SEARCH_TYPESENSE_URL ve SERP_SEARCH_TYPESENSE_API_KEY tanımlı olmalı.");
        }
    }

    /** Türkçe katlama (indeks ve sorgu aynı fonksiyonu kullanır). */
    public static String fold(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : (s == null ? "" : s).toCharArray()) {
            int i = FOLD_FROM.indexOf(c);
            b.append(i >= 0 ? FOLD_TO.charAt(i) : Character.toLowerCase(c));
        }
        return b.toString();
    }

    static String collection(long storefrontId) {
        return "store_" + storefrontId;
    }

    @Override
    public List<Long> search(long storefrontId, String query, int limit) {
        ensure(storefrontId);
        String params = "q=" + enc(fold(query)) + "&query_by=name,sku,description&num_typos=2&prefix=true&per_page=" + Math.min(Math.max(limit, 1), 250) + "&include_fields=id";
        JsonNode r = send("GET", "/collections/" + collection(storefrontId) + "/documents/search?" + params, null);
        List<Long> ids = new ArrayList<>();
        for (JsonNode h : r.path("hits")) {
            ids.add(Long.parseLong(h.path("document").path("id").asText()));
        }
        return ids;
    }

    @Override
    public void upsert(long storefrontId, List<Doc> docs) {
        if (docs.isEmpty()) {
            return;
        }
        ensure(storefrontId);
        StringBuilder jsonl = new StringBuilder();
        for (Doc d : docs) {
            ObjectNode n = JSON.createObjectNode();
            n.put("id", String.valueOf(d.id()));
            n.put("name", fold(d.name()));
            n.put("sku", fold(d.sku()));
            n.put("description", fold(d.description()));
            jsonl.append(n).append('\n');
        }
        String res = raw("POST", "/collections/" + collection(storefrontId) + "/documents/import?action=upsert", jsonl.toString(), "text/plain");
        for (String line : res.split("\n")) { // import yanıtı satır başına {"success":true|false}
            if (!line.isBlank() && !JSON.valueToTree(parse(line)).path("success").asBoolean(false)) {
                throw new BusinessRuleViolationException("Typesense belge yazımı reddetti.");
            }
        }
    }

    @Override
    public void delete(long storefrontId, List<Long> ids) {
        ensure(storefrontId);
        for (Long id : ids) {
            try {
                raw("DELETE", "/collections/" + collection(storefrontId) + "/documents/" + id, null, "application/json");
            } catch (BusinessRuleViolationException e) {
                if (!e.getMessage().contains("404")) { // zaten yoksa sorun değil
                    throw e;
                }
            }
        }
    }

    @Override
    public void recreate(long storefrontId) {
        try {
            raw("DELETE", "/collections/" + collection(storefrontId), null, "application/json");
        } catch (BusinessRuleViolationException e) {
            if (!e.getMessage().contains("404")) {
                throw e;
            }
        }
        ensured.remove(storefrontId);
        ensure(storefrontId);
    }

    @Override
    public Map<String, Object> status() {
        try {
            raw("GET", "/health", null, "application/json");
            return Map.of("engine", "typesense", "up", true);
        } catch (RuntimeException e) {
            return Map.of("engine", "typesense", "up", false);
        }
    }

    private void ensure(long storefrontId) {
        if (ensured.contains(storefrontId)) {
            return;
        }
        try {
            raw("GET", "/collections/" + collection(storefrontId), null, "application/json");
        } catch (BusinessRuleViolationException e) {
            if (!e.getMessage().contains("404")) {
                throw e;
            }
            ObjectNode schema = JSON.createObjectNode();
            schema.put("name", collection(storefrontId));
            var fields = schema.putArray("fields");
            for (String f : List.of("name", "sku", "description")) {
                fields.addObject().put("name", f).put("type", "string").put("optional", "description".equals(f));
            }
            raw("POST", "/collections", schema.toString(), "application/json");
        }
        ensured.add(storefrontId);
    }

    private JsonNode send(String method, String path, String body) {
        return parse(raw(method, path, body, "application/json"));
    }

    private static JsonNode parse(String s) {
        try {
            return JSON.readTree(s);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Typesense geçersiz yanıt verdi.");
        }
    }

    private String raw(String method, String path, String body, String contentType) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(5)).header("X-TYPESENSE-API-KEY", apiKey).header("Content-Type", contentType);
            b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() >= 400) {
                throw new BusinessRuleViolationException("Typesense isteği reddedildi (HTTP " + r.statusCode() + ").");
            }
            return r.body();
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Typesense'e ulaşılamadı: " + e.getClass().getSimpleName());
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
