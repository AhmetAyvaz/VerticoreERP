package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.StorefrontCatalogService.BulkPublishRequest;
import com.serp.service.StorefrontCatalogService.PageDto;
import com.serp.service.StorefrontPlatformService.Check;
import com.serp.service.StorefrontPlatformService.PlatformStorefront;
import com.serp.service.StorefrontPlatformService.Settings;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S2e - platform: modül + vitrin tipi açma, yayına alma kontrol listesi, durum ve bakım modu. */
@SpringBootTest
@Transactional
class StorefrontPlatformServiceTest {

    private static final Long COMPANY = 1L;
    private static final Long ACTOR = 1L;

    @Autowired StorefrontPlatformService platform;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService catalog;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired JdbcTemplate jdbc;

    private long seq = System.nanoTime() % 100000;

    @Test
    void settings_enableModuleAndTypes_createsRoles_andProtectsExistingStorefrontTypes() {
        jdbc.update("DELETE FROM company_storefront_types WHERE company_id = ?", COMPANY);
        jdbc.update("DELETE FROM roles WHERE company_id = ? AND code LIKE 'VITRIN_%'", COMPANY);

        assertThat(platform.settings(COMPANY).allowB2b()).isFalse();
        assertThatThrownBy(() -> platform.saveSettings(COMPANY, new Settings(true, false, false), ACTOR, true)).hasMessageContaining("en az bir");

        Settings saved = platform.saveSettings(COMPANY, new Settings(true, true, false), ACTOR, true);
        assertThat(saved).isEqualTo(new Settings(true, true, false));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE company_id = ? AND code LIKE 'VITRIN_%'", Integer.class, COMPANY)).isEqualTo(3);

        assertThatThrownBy(() -> storefronts.create(COMPANY, dto("B2C"))).hasMessageContaining("tanımlı değil"); // B2C satılmamış
        storefronts.create(COMPANY, dto("B2B"));
        assertThatThrownBy(() -> platform.saveSettings(COMPANY, new Settings(true, false, true), ACTOR, true)).hasMessageContaining("Vitrini olan");

        assertThat(platform.saveSettings(COMPANY, new Settings(true, true, true), ACTOR, true).allowB2c()).isTrue();
        assertThat(entitlements.allowedStorefrontTypes(COMPANY)).containsExactly("B2B", "B2C");
    }

    @Test
    void goLive_requiresEveryBlockingCheck_thenWorks_andSuspendMaintenanceAreFree() {
        platform.saveSettings(COMPANY, new Settings(true, true, true), ACTOR, true);
        StorefrontDto b2c = storefronts.create(COMPANY, dto("B2C"));

        List<Check> checks = platform.list(COMPANY).stream().filter(p -> p.storefront().getId().equals(b2c.getId())).findFirst().orElseThrow().readiness();
        assertThat(checks).filteredOn(c -> c.blocking()).extracting(Check::key).contains("DOMAIN", "WAREHOUSE", "PRODUCTS", "LEGAL_PAGES", "PAYMENT", "RETAIL_CUSTOMER");
        assertThat(checks).filteredOn(c -> !c.blocking()).extracting(Check::key).contains("SHIPPING", "NOTIFICATIONS", "SMS", "IYS", "SSL");
        assertThat(checks).filteredOn(c -> c.key().equals("IYS") || c.key().equals("SSL")).allSatisfy(c -> assertThat(c.ok()).isFalse());
        assertThatThrownBy(() -> platform.setStatus(COMPANY, b2c.getId(), "LIVE")).hasMessageContaining("kontrol listesi tamamlanmadı");

        // adım adım tamamla
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("S2E Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        Long warehouseId = warehouseRepository.saveAndFlush(w).getId();
        Long integrationId = integration(false, "HEALTHY");
        b2c.setDomain("canli" + seq + ".example.com");
        b2c.setWarehouseId(warehouseId);
        b2c.setPaymentIntegrationId(integrationId);
        StorefrontDto updated = storefronts.update(COMPANY, b2c.getId(), b2c);

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S2E-" + (seq++));
        p.setProductName("Canlı Ürün");
        p.setProductType("S2ETIP" + seq);
        p.setUnit("ADET");
        p.setSalesPrice(BigDecimal.TEN);
        p.setPurchasePrice(BigDecimal.TEN);
        p.setCurrentStock(BigDecimal.ZERO);
        productRepository.saveAndFlush(p);
        catalog.bulkPublish(COMPANY, new BulkPublishRequest(b2c.getId(), p.getProductType(), null, null));
        assertThatThrownBy(() -> platform.setStatus(COMPANY, b2c.getId(), "LIVE")).hasMessageContaining("hukuki");

        boolean hasRetail = jdbc.queryForObject("SELECT COUNT(*) FROM customers WHERE company_id = ? AND retail_default = TRUE AND is_deleted = FALSE", Integer.class, COMPANY) > 0;
        if (!hasRetail) {
            assertThatThrownBy(() -> platform.setStatus(COMPANY, b2c.getId(), "LIVE")).hasMessageContaining("Nihai"); // hukuki sayfalar tamam olsa da cari yok
            jdbc.update("INSERT INTO customers (company_id, customer_code, company_name, retail_default, is_active, balance, risk_limit, created_at) VALUES (?, ?, 'Nihai Tüketici', TRUE, TRUE, 0, 0, now())", COMPANY, "S11-" + (seq++));
        }
        for (PageDto page : catalog.listPages(COMPANY, b2c.getId())) {
            catalog.updatePage(COMPANY, page.id(), new PageDto(page.id(), page.storefrontId(), page.pageType(), page.slug(), page.title(),
                    "Metin", true, true, page.sortOrder(), page.isRequired()));
        }
        assertThat(platform.setStatus(COMPANY, b2c.getId(), "LIVE").getStatus()).isEqualTo("LIVE");
        assertThat(updated.getStatus()).isEqualTo("DRAFT");

        platform.setMaintenance(COMPANY, b2c.getId(), true);
        assertThat(platform.list(COMPANY).stream().filter(x -> x.storefront().getId().equals(b2c.getId())).findFirst().orElseThrow().maintenanceMode()).isTrue();
        assertThat(platform.setStatus(COMPANY, b2c.getId(), "SUSPENDED").getStatus()).isEqualTo("SUSPENDED");

        // ödeme entegrasyonu test modundaysa canlıya çıkılamaz
        jdbc.update("UPDATE integration_configs SET is_test_mode = TRUE WHERE id = ?", integrationId);
        assertThatThrownBy(() -> platform.setStatus(COMPANY, b2c.getId(), "LIVE")).hasMessageContaining("Ödeme entegrasyonu");
    }

    @Test
    void b2bPaymentIsOptional_andGoLiveRequiresTheModule() {
        platform.saveSettings(COMPANY, new Settings(true, true, true), ACTOR, true);
        StorefrontDto b2b = storefronts.create(COMPANY, dto("B2B"));
        PlatformStorefront view = platform.list(COMPANY).stream().filter(p -> p.storefront().getId().equals(b2b.getId())).findFirst().orElseThrow();
        Check payment = view.readiness().stream().filter(c -> c.key().equals("PAYMENT")).findFirst().orElseThrow();
        assertThat(payment.blocking()).isFalse();
        assertThat(payment.ok()).isTrue();

        platform.saveSettings(COMPANY, new Settings(false, true, true), ACTOR, true);
        assertThatThrownBy(() -> platform.setStatus(COMPANY, b2b.getId(), "LIVE")).hasMessageContaining("modülü");
    }

    @Test
    void clearPlan_doesNotSilentlyTurnOnTheStorefrontModule() {
        entitlements.setModules(COMPANY, java.util.Map.of("STOREFRONT", false), ACTOR, true);
        entitlements.clearPlan(COMPANY, ACTOR);
        assertThat(entitlements.isEnabled(COMPANY, "STOREFRONT")).isFalse();
        assertThat(entitlements.isEnabled(COMPANY, "SALES")).isTrue();

        entitlements.setModules(COMPANY, java.util.Map.of("STOREFRONT", true), ACTOR, true);
        entitlements.clearPlan(COMPANY, ACTOR);
        assertThat(entitlements.isEnabled(COMPANY, "STOREFRONT")).isTrue(); // açıkça açılmış olan korunur
    }

    private StorefrontDto dto(String type) {
        StorefrontDto d = new StorefrontDto();
        d.setCode("S2E-" + (seq++));
        d.setName("Platform Test Vitrini");
        d.setStorefrontType(type);
        return d;
    }

    private Long integration(boolean testMode, String health) {
        return jdbc.queryForObject("INSERT INTO integration_configs (company_id, category, provider_code, name, is_active, is_test_mode, last_health_status) "
                + "VALUES (?, 'PAYMENT_GATEWAY', 'IYZICO', ?, TRUE, ?, ?) RETURNING id", Long.class, COMPANY, "S2E iyzico " + (seq++), testMode, health);
    }
}
