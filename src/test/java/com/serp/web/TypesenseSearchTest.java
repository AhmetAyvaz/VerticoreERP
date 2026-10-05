package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.service.CompanyEntitlementService;
import com.serp.service.StorefrontCatalogService;
import com.serp.service.StorefrontCatalogService.ProductEntryDto;
import com.serp.service.StorefrontService;
import com.serp.service.search.StoreSearchIndexer;
import com.serp.web.dto.StorefrontDto;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. Faz S / S13 - harici arama motoru (Typesense) entegrasyonu, SAHTE Typesense sunucusuyla (gerçek sunucu bu makinede yok): koleksiyon kurulumu, API anahtarı, belge yazımı (katlanmış metin),
 * hash'e dayalı artımlı senkron, silme, ERP süzgecinin dizindeki bayat sonucu elemesi, sunucu hatasında PostgreSQL'e düşüş ve tam yeniden indeksleme.
 */
@SpringBootTest(properties = {"serp.search.engine=typesense", "serp.search.typesense.api-key=test-key"})
@AutoConfigureMockMvc
@Transactional
class TypesenseSearchTest {

    private static final Long COMPANY = 1L;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static HttpServer server;
    private static int port;
    static final Map<String, JsonNode> docs = new ConcurrentHashMap<>();
    static final List<String> calls = new CopyOnWriteArrayList<>();
    static volatile boolean failing;
    static volatile String lastKey;
    static volatile boolean collectionExists;

    static {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            port = server.getAddress().getPort();
            server.createContext("/", ex -> {
                String m = ex.getRequestMethod();
                String path = ex.getRequestURI().getPath();
                String query = ex.getRequestURI().getRawQuery();
                lastKey = ex.getRequestHeaders().getFirst("X-TYPESENSE-API-KEY");
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                calls.add(m + " " + path);
                int code = 200;
                String out = "{}";
                if (!"test-key".equals(lastKey)) {
                    code = 401;
                } else if (failing && path.contains("/documents/search")) {
                    code = 500;
                } else if (path.equals("/health")) {
                    out = "{\"ok\":true}";
                } else if (m.equals("GET") && path.matches("/collections/store_\\d+")) {
                    code = collectionExists ? 200 : 404;
                } else if (m.equals("POST") && path.equals("/collections")) {
                    collectionExists = true;
                    code = 201;
                } else if (m.equals("DELETE") && path.matches("/collections/store_\\d+")) {
                    docs.clear();
                    collectionExists = false;
                } else if (m.equals("POST") && path.endsWith("/documents/import")) {
                    StringBuilder sb = new StringBuilder();
                    for (String line : body.split("\n")) {
                        if (!line.isBlank()) {
                            JsonNode n = JSON.readTree(line);
                            docs.put(n.get("id").asText(), n);
                            sb.append("{\"success\":true}\n");
                        }
                    }
                    out = sb.toString();
                } else if (m.equals("DELETE") && path.contains("/documents/")) {
                    docs.remove(path.substring(path.lastIndexOf('/') + 1));
                } else if (m.equals("GET") && path.endsWith("/documents/search")) {
                    String q = java.net.URLDecoder.decode(query.replaceAll(".*q=([^&]*).*", "$1"), StandardCharsets.UTF_8);
                    List<String> hits = new ArrayList<>();
                    for (JsonNode d : docs.values()) {
                        if (matches(d.get("name").asText() + " " + d.get("sku").asText(), q)) {
                            hits.add("{\"document\":{\"id\":\"" + d.get("id").asText() + "\"}}");
                        }
                    }
                    out = "{\"hits\":[" + String.join(",", hits) + "]}";
                }
                byte[] bytes = out.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(code, bytes.length);
                ex.getResponseBody().write(bytes);
                ex.close();
            });
            server.start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sahte yazım toleransı: kelime başına en fazla 2 düzenleme mesafesi. */
    static boolean matches(String text, String q) {
        for (String w : text.split("\\s+")) {
            if (w.contains(q) || distance(w, q) <= 2) {
                return true;
            }
        }
        return false;
    }

    static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            d[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            d[0][j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
        }
        return d[a.length()][b.length()];
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("serp.search.typesense.url", () -> "http://127.0.0.1:" + port);
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @Autowired MockMvc mvc;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService content;
    @Autowired ProductRepository productRepository;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired StoreSearchIndexer indexer;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;
    private Long sfId;
    private String host;

    private void shop() {
        docs.clear();
        calls.clear();
        failing = false;
        collectionExists = false;
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("TS-" + (seq++));
        d.setName("Arama");
        d.setStorefrontType("B2C");
        d.setDomain("ara" + (seq++) + ".example.com");
        d.setStockDisplay("NONE");
        d.setOutOfStockAction("CLOSE_SALE");
        StorefrontDto c = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, c.getId(), "TEST");
        sfId = c.getId();
        host = c.getDomain();
    }

    private Product publish(String name) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("TS-" + (seq++));
        p.setProductName(name);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("10.00"));
        p.setPurchasePrice(new BigDecimal("10.00"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("9"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(true);
        p = productRepository.saveAndFlush(p);
        content.createProduct(COMPANY, new ProductEntryDto(null, sfId, p.getId(), null, null, null, null, null, "Kısa", "Uzun", null, null, 0, true, null));
        em.flush();
        return p;
    }

    private void search(String q, String expectedName) throws Exception {
        var r = mvc.perform(get("/api/store/products?q=" + q).header("X-Store-Host", host));
        if (expectedName == null) {
            r.andExpect(jsonPath("$.total").value(0));
        } else {
            r.andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].name").value(expectedName));
        }
    }

    @Test
    void incrementalSync_searchThroughEngine_staleHitsFilteredByErp_andFallbackOnFailure() throws Exception {
        shop();
        Product celik = publish("Çelik Hasır");
        Product demir = publish("Demir Boru");

        assertThat(indexer.sync(sfId)).isEqualTo(2);
        assertThat(lastKey).isEqualTo("test-key");
        assertThat(calls).contains("POST /collections"); // koleksiyon ilk kullanımda kuruldu
        assertThat(docs.values().stream().map(d -> d.get("name").asText())).containsExactlyInAnyOrder("celik hasir", "demir boru"); // Türkçe katlanmış indeks
        assertThat(indexer.sync(sfId)).isZero(); // değişmeyen yeniden gönderilmez

        // arama motordan geçer (yazım hatası motorun işi); Türkçe katlama sorguya da uygulanır
        search("demr", "Demir Boru");
        search("Çelik", "Çelik Hasır");
        search("xxxxxx", null);

        // ürün adı değişir → yalnız o belge yeniden gönderilir
        celik.setProductName("Çelik Hasır");
        jdbc.update("update storefront_products set display_name = 'Nervürlü Çelik Hasır' where product_id = ?", celik.getId());
        assertThat(indexer.sync(sfId)).isEqualTo(1);

        // dizin henüz güncellenmeden ürün yayından kalkar: ERP süzgeci bayat sonucu eler
        jdbc.update("update storefront_products set is_published = false where product_id = ?", demir.getId());
        search("demir", null);
        assertThat(indexer.sync(sfId)).isEqualTo(1); // silme gönderildi
        assertThat(docs).hasSize(1);

        // motor hata verirse mağaza durmaz: PostgreSQL aramasına düşer
        failing = true;
        search("celik", "Nervürlü Çelik Hasır");
    }

    @Test
    void fullReindex_recreatesCollectionAndResendsEverything() throws Exception {
        shop();
        publish("Alüminyum Profil");
        publish("Bakır Tel");
        indexer.sync(sfId);
        assertThat(docs).hasSize(2);
        calls.clear();

        assertThat(indexer.reindex(sfId)).isEqualTo(2);
        assertThat(calls).contains("DELETE /collections/store_" + sfId, "POST /collections"); // baştan kuruldu
        assertThat(docs).hasSize(2);
    }
}
