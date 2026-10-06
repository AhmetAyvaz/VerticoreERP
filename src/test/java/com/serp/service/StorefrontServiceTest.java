package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S2b - vitrin kaydı/ayarları: varsayılanlar, doğrulama, alan adı tekilliği, durum yetkisi, şirket izolasyonu. */
@SpringBootTest
@Transactional
class StorefrontServiceTest {

    private static final Long COMPANY = 1L;
    private static final Long OTHER = 666L;

    @Autowired CompanyEntitlementService entitlements;
    @Autowired StorefrontService service;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired JdbcTemplate jdbc;

    private long seq = System.nanoTime() % 100000;

    @org.junit.jupiter.api.BeforeEach
    void allowStorefrontTypes() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        entitlements.setAllowedStorefrontTypes(OTHER, true, true);
    }

    @Test
    void create_appliesTypeSpecificDefaults_andForcesB2cOrderSettings() {
        StorefrontDto b2b = service.create(COMPANY, dto("B2B"));
        assertThat(b2b.getStatus()).isEqualTo("DRAFT");
        assertThat(b2b.getVatDisplay()).isEqualTo("EXCLUDED");
        assertThat(b2b.getStockDisplay()).isEqualTo("QUANTITY");
        assertThat(b2b.getOrderApproval()).isEqualTo("AUTO");

        StorefrontDto in = dto("B2C");
        in.setOrderApproval("MANUAL");
        in.setCheckoutMode("QUOTE");
        StorefrontDto b2c = service.create(COMPANY, in);
        assertThat(b2c.getVatDisplay()).isEqualTo("INCLUDED");
        assertThat(b2c.getStockDisplay()).isEqualTo("STATUS");
        assertThat(b2c.getOrderApproval()).isEqualTo("AUTO");   // B2C'de geçerli değil
        assertThat(b2c.getCheckoutMode()).isEqualTo("ORDER");
        assertThat(b2c.getCartRetentionDays()).isEqualTo(30);
        assertThat(service.list(COMPANY)).extracting(StorefrontDto::getId).contains(b2b.getId(), b2c.getId());
    }

    @Test
    void tempAddress_isUnique_andPublicUrlFollowsDomain() {
        String addr = "10.1." + (seq % 200) + "." + (seq % 100 + 1) + ":3100";
        StorefrontDto a = dto("B2C");
        a.setTempAddress(addr.toUpperCase());
        StorefrontDto saved = service.create(COMPANY, a);
        assertThat(saved.getTempAddress()).isEqualTo(addr);
        assertThat(saved.getPublicUrl()).isEqualTo("http://" + addr);
        StorefrontDto b = dto("B2C");
        b.setTempAddress(addr);
        assertThatThrownBy(() -> service.create(COMPANY, b)).isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("geçici adres");
        saved.setDomain("magaza" + seq + ".example.com");
        saved.setTempAddress(null);
        assertThat(service.update(COMPANY, saved.getId(), saved).getPublicUrl()).isEqualTo("https://magaza" + seq + ".example.com");
    }

    @Test
    void validation_rejectsBadInput() {
        assertInvalid(d -> d.setCode("a b"), "kodu");
        assertInvalid(d -> d.setName(" "), "adı");
        assertInvalid(d -> d.setStorefrontType("B2X"), "tipi");
        assertInvalid(d -> d.setDomain("http://x.com"), "alan adı");
        assertInvalid(d -> d.setDomain("localhost"), "alan adı");
        assertInvalid(d -> d.setTempAddress("130.61.11.155"), "Geçici adres"); // port zorunlu
        assertInvalid(d -> d.setTempAddress("http://130.61.11.155:3100"), "Geçici adres");
        assertInvalid(d -> d.setPrimaryColor("red"), "Renk");
        assertInvalid(d -> d.setFontKey("COMIC_SANS"), "Yazı tipi");
        assertInvalid(d -> d.setLogoDataUri("javascript:alert(1)"), "Logo");
        assertInvalid(d -> d.setCartRetentionDays(0), "Sepet");
        assertInvalid(d -> d.setDefaultRiskLimit(new BigDecimal("-1")), "risk");
        assertInvalid(d -> d.setOutOfStockAction("PREORDER"), "Ön sipariş");
        assertInvalid(d -> d.setStatus("LIVE"), "platform");
        assertInvalid(d -> d.setStockDisplay("ALL"), "Stok gösterimi");

        StorefrontDto ok = dto("B2C");
        ok.setOutOfStockAction("PREORDER");
        ok.setPreorderLeadDays(7);
        ok.setDomain("  Magaza.Ornek-Firma.com.tr ");
        ok.setPrimaryColor("#1a2b3c");
        ok.setFontKey("inter");
        StorefrontDto saved = service.create(COMPANY, ok);
        assertThat(saved.getDomain()).isEqualTo("magaza.ornek-firma.com.tr");
        assertThat(saved.getPrimaryColor()).isEqualTo("#1A2B3C");
        assertThat(saved.getFontKey()).isEqualTo("INTER");
        assertThat(saved.getPreorderLeadDays()).isEqualTo(7);
    }

    @Test
    void codeIsUniquePerCompany_domainIsUniqueAcrossCompanies_andFreedOnDelete() {
        StorefrontDto a = dto("B2C");
        a.setDomain("benzersiz" + seq + ".example.com");
        StorefrontDto saved = service.create(COMPANY, a);

        StorefrontDto sameCode = dto("B2C");
        sameCode.setCode(saved.getCode().toLowerCase());
        assertThatThrownBy(() -> service.create(COMPANY, sameCode)).hasMessageContaining("vitrin kodu");
        service.create(OTHER, withCode(dto("B2C"), saved.getCode())); // başka şirkette aynı kod serbest

        StorefrontDto sameDomain = dto("B2B");
        sameDomain.setDomain(a.getDomain().toUpperCase(java.util.Locale.ROOT));
        assertThatThrownBy(() -> service.create(OTHER, sameDomain)).hasMessageContaining("alan adı");

        service.delete(COMPANY, saved.getId());
        service.create(OTHER, sameDomain); // taslak silinince alan adı serbest
    }

    @Test
    void statusRules_companyMovesDraftTestOnly_platformGoesLive_liveIsProtected() {
        StorefrontDto created = service.create(COMPANY, dto("B2B"));

        created.setStatus("TEST");
        assertThat(service.update(COMPANY, created.getId(), created).getStatus()).isEqualTo("TEST");

        StorefrontDto live = service.setStatusByPlatform(COMPANY, created.getId(), "LIVE");
        assertThat(live.getStatus()).isEqualTo("LIVE");

        live.setStatus("DRAFT");
        assertThatThrownBy(() -> service.update(COMPANY, created.getId(), live)).hasMessageContaining("platform");
        live.setStatus("LIVE");
        live.setStorefrontType("B2C");
        assertThatThrownBy(() -> service.update(COMPANY, created.getId(), live)).hasMessageContaining("taslak");
        assertThatThrownBy(() -> service.delete(COMPANY, created.getId())).hasMessageContaining("taslak");
        assertThatThrownBy(() -> service.setStatusByPlatform(COMPANY, created.getId(), "BOGUS")).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void linkedRecords_mustBelongToTheSameCompany() {
        Warehouse own = warehouse(COMPANY);
        Warehouse foreign = warehouse(OTHER);

        StorefrontDto ok = dto("B2C");
        ok.setWarehouseId(own.getId());
        assertThat(service.create(COMPANY, ok).getWarehouseId()).isEqualTo(own.getId());

        StorefrontDto bad = dto("B2C");
        bad.setWarehouseId(foreign.getId());
        assertThatThrownBy(() -> service.create(COMPANY, bad)).hasMessageContaining("Depo");

        StorefrontDto badIntegration = dto("B2C");
        Long nonGateway = jdbc.queryForObject("SELECT id FROM integration_configs WHERE category <> 'PAYMENT_GATEWAY' LIMIT 1", Long.class);
        if (nonGateway != null) {
            badIntegration.setPaymentIntegrationId(nonGateway);
            assertThatThrownBy(() -> service.create(COMPANY, badIntegration)).hasMessageContaining("Ödeme entegrasyonu");
        }
    }

    @Test
    void otherCompanyCannotReadChangeOrDelete_andStaleVersionIsRejected() {
        StorefrontDto mine = service.create(COMPANY, dto("B2C"));
        assertThatThrownBy(() -> service.get(OTHER, mine.getId())).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.update(OTHER, mine.getId(), mine)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.delete(OTHER, mine.getId())).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.setStatusByPlatform(OTHER, mine.getId(), "TEST")).hasMessageContaining("bulunamadı");
        assertThat(service.list(OTHER)).extracting(StorefrontDto::getId).doesNotContain(mine.getId());

        StorefrontDto stale = service.get(COMPANY, mine.getId());
        stale.setVersion(mine.getVersion() + 5);
        assertThatThrownBy(() -> service.update(COMPANY, mine.getId(), stale)).hasMessageContaining("değiştirilmiş");
    }

    private void assertInvalid(java.util.function.Consumer<StorefrontDto> mutate, String messagePart) {
        StorefrontDto d = dto("B2C");
        mutate.accept(d);
        assertThatThrownBy(() -> service.create(COMPANY, d)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining(messagePart);
    }

    private StorefrontDto dto(String type) {
        StorefrontDto d = new StorefrontDto();
        d.setCode("S2B-" + (seq++));
        d.setName("Test Vitrin");
        d.setStorefrontType(type);
        return d;
    }

    private static StorefrontDto withCode(StorefrontDto d, String code) {
        d.setCode(code);
        return d;
    }

    private Warehouse warehouse(Long companyId) {
        Warehouse w = new Warehouse();
        w.setCompanyId(companyId);
        w.setWarehouseName("S2B Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.saveAndFlush(w);
    }
}
