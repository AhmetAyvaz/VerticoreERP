package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.serp.domain.inventory.Product;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.repository.ProductRepository;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.marketplace.MarketplaceProvider;
import com.serp.service.marketplace.MarketplaceSyncService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S10a - pazaryeri çerçevesi (SAHTE sağlayıcı ile): uzlaştırma yalnız değişeni kuyruğa alır, oran sınırı, geri çekilmeli yeniden deneme, FAILED, idempotent sipariş içe aktarma. */
@SpringBootTest
@Transactional
class MarketplaceSyncTest {

    private static final Long COMPANY = 1L;

    /** Gerçek bir pazaryeri DEĞİL: çağrıları kaydeder, istenirse hata verir. */
    static class FakeProvider implements MarketplaceProvider {
        final List<String> calls = new ArrayList<>();
        boolean failing;
        int perMinute = 100;
        List<IncomingOrder> orders = new ArrayList<>();

        @Override public String code() { return "FAKE"; }
        @Override public int callsPerMinute() { return perMinute; }
        @Override public void pushStock(IntegrationContext ctx, String externalId, BigDecimal quantity) { record("STOCK " + externalId + " " + quantity.stripTrailingZeros().toPlainString()); }
        @Override public void pushPrice(IntegrationContext ctx, String externalId, BigDecimal price, String currency) { record("PRICE " + externalId + " " + price + " " + currency); }
        @Override public List<IncomingOrder> pullOrders(IntegrationContext ctx, LocalDateTime since) { return orders; }

        private void record(String s) {
            if (failing) {
                throw new IllegalStateException("sağlayıcı hatası");
            }
            calls.add(s);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean FakeProvider fakeProvider() { return new FakeProvider(); }
    }

    @Autowired MarketplaceSyncService sync;
    @Autowired FakeProvider provider;
    @Autowired ProductRepository productRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.serp.service.ChannelOrderService channelOrders;
    @Autowired com.serp.service.marketplace.TrendyolMarketplaceProvider trendyol;
    @Autowired com.serp.service.StoreOrderProcessor storeProcessor;
    @Autowired com.serp.repository.WarehouseRepository warehouses;
    @Autowired com.serp.repository.CustomerRepository customers;
    @MockBean IntegrationConfigService integrations;

    private Product product(String stock, String price) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("MP-" + System.nanoTime() % 1_000_000);
        p.setProductName("Pazaryeri Ürünü");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(price));
        p.setPurchasePrice(new BigDecimal(price));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal(stock));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(true);
        return productRepository.saveAndFlush(p);
    }

    private void configured() {
        when(integrations.resolveActive(eq(COMPANY), eq(IntegrationCategory.MARKETPLACE))).thenReturn(Optional.of(
                new IntegrationContext(COMPANY, 1L, IntegrationCategory.MARKETPLACE, "FAKE", true, Map.of())));
        provider.calls.clear();
        provider.failing = false;
        provider.perMinute = 100;
    }

    @Test
    void reconcileQueuesOnlyChanges_andDrainPushesThem() {
        configured();
        Product p = product("10", "100.00");
        sync.mapListing(COMPANY, "FAKE", p.getId(), "EXT-1");
        assertThat(sync.reconcile(COMPANY)).isEqualTo(2); // ilk gönderim: stok + fiyat
        assertThat(sync.drain(50)).isEqualTo(2);
        assertThat(provider.calls).containsExactlyInAnyOrder("STOCK EXT-1 10", "PRICE EXT-1 100.00 TRY");

        provider.calls.clear();
        assertThat(sync.reconcile(COMPANY)).isZero(); // değişiklik yok → gönderim yok
        jdbc.update("update products set current_stock = 7 where id = ?", p.getId());
        assertThat(sync.reconcile(COMPANY)).isEqualTo(1);
        assertThat(sync.reconcile(COMPANY)).isZero(); // aynı iş tekrar kuyruğa yazılmaz
        assertThat(sync.drain(50)).isEqualTo(1);
        assertThat(provider.calls).containsExactly("STOCK EXT-1 7");
    }

    @Test
    void failureBacksOffThenGivesUp_andRateLimitStopsBatch() {
        configured();
        Product p = product("5", "10.00");
        sync.mapListing(COMPANY, "FAKE", p.getId(), "EXT-2");
        sync.reconcile(COMPANY);
        provider.failing = true;
        sync.drain(50);
        assertThat(jdbc.queryForObject("select count(*) from marketplace_sync_queue where status = 'PENDING' and attempts = 1 and next_attempt_at > now()", Integer.class)).isEqualTo(2); // geri çekilme

        // vadesi gelince tekrar dener; 5 denemeden sonra FAILED
        for (int i = 0; i < 4; i++) {
            jdbc.update("update marketplace_sync_queue set next_attempt_at = now() - interval '1 minute' where status = 'PENDING'");
            sync.drain(50);
        }
        assertThat(jdbc.queryForObject("select count(*) from marketplace_sync_queue where status = 'FAILED' and attempts = 5", Integer.class)).isEqualTo(2);

        // oran sınırı: dakikada 1 çağrı → bu turda yalnız biri gider
        Product q = product("3", "20.00");
        sync.mapListing(COMPANY, "FAKE", q.getId(), "EXT-3");
        jdbc.update("delete from marketplace_sync_queue");
        sync.reconcile(COMPANY);
        provider.failing = false;
        provider.perMinute = 1;
        provider.calls.clear();
        int sent = sync.drain(50);
        assertThat(sent).isLessThanOrEqualTo(1);
    }

    @Test
    void mappingValidation_andOrderImportIsIdempotentWithCommission() {
        configured();
        Product p = product("1", "1.00");
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class, () -> sync.mapListing(COMPANY, "YOK", p.getId(), "X"));
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class, () -> sync.mapListing(COMPANY, "FAKE", p.getId(), " "));
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class, () -> sync.mapListing(COMPANY, "FAKE", 999_999_999L, "X"));

        provider.orders = List.of(new MarketplaceProvider.IncomingOrder("SIP-9", "TRY", new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("10.00"), new BigDecimal("15.50"),
                List.of(new MarketplaceProvider.IncomingLine("EXT-1", BigDecimal.ONE, new BigDecimal("100.00"), new BigDecimal("20")))));
        assertThat(sync.importOrders(COMPANY, "FAKE", LocalDateTime.now().minusDays(1))).isEqualTo(1);
        assertThat(sync.importOrders(COMPANY, "FAKE", LocalDateTime.now().minusDays(1))).isZero(); // aynı sipariş tekrar gelirse çoğalmaz
        Map<String, Object> o = jdbc.queryForMap("select * from channel_orders where company_id = 1 and external_ref = 'FAKE:SIP-9'");
        assertThat(o.get("source_channel")).isEqualTo("MARKETPLACE");
        assertThat((BigDecimal) o.get("grand_total")).isEqualByComparingTo("130.00");
        assertThat((String) o.get("payload")).contains("\"commission\":15.50");
        assertThat(String.valueOf(o.get("channel_order_no"))).startsWith("PZ");
    }

    @Test
    void importedOrder_becomesErpOrder_unmappedProductErrorsThenRetrySucceeds() {
        configured();
        Product p = product("10", "100.00");
        var w = new com.serp.domain.inventory.Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Pazaryeri Depo " + System.nanoTime() % 100000);
        w.setWarehouseType(com.serp.domain.inventory.WarehouseType.FIXED);
        w = warehouses.saveAndFlush(w);
        jdbc.update("insert into warehouse_stock (company_id, product_id, warehouse_id, quantity) values (?, ?, ?, 10)", COMPANY, p.getId(), w.getId());
        var c = new com.serp.domain.sales.Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("MP-C-" + System.nanoTime() % 100000);
        c.setCompanyName("Pazaryeri Carisi");
        c = customers.saveAndFlush(c);

        provider.orders = List.of(new MarketplaceProvider.IncomingOrder("SIP-77", "TRY", new BigDecimal("200.00"), new BigDecimal("40.00"), BigDecimal.ZERO, new BigDecimal("25.00"),
                List.of(new MarketplaceProvider.IncomingLine("EXT-77", new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("20")))));
        // ayar ve eşleme yok → sipariş kaydedilir ama "Hata"
        assertThat(sync.importOrders(COMPANY, "FAKE", LocalDateTime.now().minusDays(1))).isEqualTo(1);
        Map<String, Object> o = jdbc.queryForMap("select id, status, error_message from channel_orders where company_id = 1 and external_ref = 'FAKE:SIP-77'");
        assertThat(o.get("status")).isEqualTo("ERROR");
        assertThat((String) o.get("error_message")).contains("Pazaryeri ayarı");

        // kurum ayarı ve eşlemeyi yapar, "Yeniden dene" (retry → RECEIVED → işle)
        sync.saveSettings(COMPANY, "FAKE", c.getId(), w.getId());
        Long coId = ((Number) o.get("id")).longValue();
        channelOrders.retry(COMPANY, coId, null);
        assertThat(storeProcessor.process(COMPANY, coId).status()).isEqualTo("ERROR"); // ürün hâlâ eşlenmemiş
        assertThat(jdbc.queryForObject("select error_message from channel_orders where id = ?", String.class, coId)).contains("Eşlenmemiş");

        sync.mapListing(COMPANY, "FAKE", p.getId(), "EXT-77");
        channelOrders.retry(COMPANY, coId, null);
        assertThat(storeProcessor.process(COMPANY, coId).status()).isEqualTo("PROCESSED");
        Map<String, Object> so = jdbc.queryForMap("select * from sales_orders where company_id = 1 and channel_order_no = (select channel_order_no from channel_orders where id = ?)", coId);
        assertThat(so.get("source_channel")).isEqualTo("MARKETPLACE");
        assertThat(so.get("payment_status")).isEqualTo("PAID");
        assertThat(so.get("status")).isEqualTo("APPROVED");
        assertThat((BigDecimal) so.get("grand_total")).isEqualByComparingTo("240.00");
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("2");
        // ayar doğrulaması
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class, () -> sync.saveSettings(COMPANY, "FAKE", 999_999_999L, 999_999_999L));
    }

    @Test
    void trendyolWithoutKeys_runsInSimulation_andParsesRealResponseShape() throws Exception {
        var ctx = new IntegrationContext(COMPANY, 1L, IntegrationCategory.MARKETPLACE, "TRENDYOL", true, Map.of()); // anahtar yok → simülasyon
        when(integrations.resolveActive(eq(COMPANY), eq(IntegrationCategory.MARKETPLACE))).thenReturn(Optional.of(ctx));
        assertThat(trendyol.healthCheck(ctx).status()).isEqualTo("HEALTHY");
        Product p = product("10", "100.00");
        sync.mapListing(COMPANY, "TRENDYOL", p.getId(), "BARKOD-1");
        trendyol.pushStock(ctx, "BARKOD-1", BigDecimal.TEN); // simülasyon: dış çağrı yok, hata yok
        assertThat(sync.importOrders(COMPANY, "TRENDYOL", LocalDateTime.now().minusDays(1))).isEqualTo(1);
        assertThat(sync.importOrders(COMPANY, "TRENDYOL", LocalDateTime.now().minusDays(1))).isZero(); // günlük sabit dış kimlik: çoğalmaz
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where company_id = 1 and external_ref like 'TRENDYOL:SIM-%'", Integer.class)).isEqualTo(1);

        // gerçek yanıt biçimi (KDV dahil fiyat → net + KDV, komisyon oranı)
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"content\":[{\"orderNumber\":\"7001\",\"currencyCode\":\"TRY\",\"cargoDeliveryAmount\":0,"
                + "\"lines\":[{\"barcode\":\"BARKOD-1\",\"quantity\":2,\"price\":120.00,\"vatRate\":20,\"commission\":10}]}]}");
        var orders = com.serp.service.marketplace.TrendyolMarketplaceProvider.parseOrders(json);
        assertThat(orders).hasSize(1);
        assertThat(orders.get(0).net()).isEqualByComparingTo("200.00");
        assertThat(orders.get(0).vat()).isEqualByComparingTo("40.00");
        assertThat(orders.get(0).commission()).isEqualByComparingTo("24.00"); // 240 * %10
        assertThat(orders.get(0).lines().get(0).unitNet()).isEqualByComparingTo("100.00");
    }
}
