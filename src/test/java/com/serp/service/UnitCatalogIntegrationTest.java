package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.user.UserRole;
import com.serp.repository.ProductRepository;
import com.serp.repository.ProductUnitRepository;
import com.serp.repository.UnitRepository;
import com.serp.web.ProductController;
import com.serp.web.dto.ProductDto;
import com.serp.web.dto.ProductUnitDto;
import com.serp.web.dto.UnitDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Birim Tanımlama Aşama 1+2: GİB Birim Kodu / sembol kuralları, teknik anahtarın (code = Birim Kodu)
 * üretimi ve ürün kartının {@code unit_id} bağlantısı (id ile ya da yalnızca kodla gelen istek).
 * GİB kodları bilerek nadir kullanılanlardan seçilir (yerel veritabanında çakışma olmasın); test
 * transaction içinde çalışıp geri alınır.
 */
@SpringBootTest
@Transactional
class UnitCatalogIntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired UnitService unitService;
    @Autowired UnitRepository unitRepository;
    @Autowired ProductController productController;
    @Autowired ProductRepository productRepository;
    @Autowired ProductUnitRepository productUnitRepository;

    @BeforeEach
    void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new com.serp.security.AuthenticatedPrincipal(1L, COMPANY, "unit.test.user", UserRole.ADMIN, 0L),
                "x", List.of()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private UnitDto unitRequest(String gibCode, String name, String symbol) {
        UnitDto dto = new UnitDto();
        dto.setGibCode(gibCode);
        dto.setName(name);
        dto.setSymbol(symbol);
        return dto;
    }

    private ProductDto productRequest(String name) {
        ProductDto dto = new ProductDto();
        dto.setProductName(name);
        dto.setPurchasePrice(BigDecimal.TEN);
        dto.setSalesPrice(new BigDecimal("15"));
        dto.setPurchaseVatRate(new BigDecimal("20"));
        dto.setSalesVatRate(new BigDecimal("20"));
        return dto;
    }

    @Test
    void create_requiresGibCodeFromList() {
        assertThatThrownBy(() -> unitService.create(COMPANY, unitRequest(null, "Adt", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("GİB Birim Kodu");
        assertThatThrownBy(() -> unitService.create(COMPANY, unitRequest("ZZZ", "Yok", null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_defaultsNameAndSymbolFromGibCode_andUsesUnitNoAsTechnicalKey() {
        UnitDto created = unitService.create(COMPANY, unitRequest("INH", null, null));

        assertThat(created.getName()).isEqualTo("İnç");
        assertThat(created.getSymbol()).isEqualTo("in");
        assertThat(created.getUnitNo()).startsWith("BR-");
        assertThat(created.getCode()).isEqualTo(created.getUnitNo());
    }

    @Test
    void create_keepsUserTypedNameAndSymbol() {
        UnitDto created = unitService.create(COMPANY, unitRequest("FOT", "Ayak", "ayk."));

        assertThat(created.getName()).isEqualTo("Ayak");
        assertThat(created.getSymbol()).isEqualTo("ayk.");
    }

    @Test
    void gibCode_isUniquePerCompany() {
        unitService.create(COMPANY, unitRequest("YRD", null, null));

        assertThatThrownBy(() -> unitService.create(COMPANY, unitRequest("YRD", "Baska Yarda", null)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("YRD");
    }

    @Test
    void update_keepsTechnicalCodeAndChangesGibCode() {
        UnitDto created = unitService.create(COMPANY, unitRequest("LBR", null, null));

        UnitDto changed = unitService.update(COMPANY, created.getId(), unitRequest("ONZ", "Ons", null));

        assertThat(changed.getCode()).isEqualTo(created.getCode());
        assertThat(changed.getGibCode()).isEqualTo("ONZ");
        assertThat(changed.getUnitNo()).isEqualTo(created.getUnitNo());
    }

    @Test
    void eInvoiceUnit_resolvesGibCode_andFallsBackToLegacyText() {
        UnitDto created = unitService.create(COMPANY, unitRequest("DMT", null, null));

        assertThat(unitService.eInvoiceUnit(COMPANY, created.getCode())).isEqualTo("DMT");
        assertThat(unitService.eInvoiceUnit(COMPANY, "ESKI-YAZIM")).isEqualTo("ESKI-YAZIM");
        assertThat(unitService.eInvoiceUnit(COMPANY, null)).isNull();
    }

    @Test
    void product_savedWithUnitId_syncsCodeAndReturnsLabels() {
        UnitDto base = unitService.create(COMPANY, unitRequest("KWH", null, null));
        UnitDto alt = unitService.create(COMPANY, unitRequest("MWH", null, null));

        ProductDto request = productRequest("Birim Id Urunu");
        request.setUnitId(base.getId());
        ProductUnitDto altLine = new ProductUnitDto();
        altLine.setUnitId(alt.getId());
        altLine.setBaseMultiplier(new BigDecimal("1000"));
        request.setUnits(List.of(altLine));

        ProductDto saved = productController.create(request);

        assertThat(saved.getUnit()).isEqualTo(base.getCode());
        assertThat(saved.getUnitId()).isEqualTo(base.getId());
        assertThat(saved.getUnitName()).isEqualTo("Kilowatt Saat");
        assertThat(saved.getUnitSymbol()).isEqualTo("kWh");
        var entity = productRepository.findById(saved.getId()).orElseThrow();
        assertThat(entity.getUnitId()).isEqualTo(base.getId());
        var lines = productUnitRepository.findByCompanyIdAndProductIdOrderBySortOrderAscUnitCodeAsc(COMPANY, saved.getId());
        assertThat(lines).extracting(l -> l.getUnitId()).contains(base.getId(), alt.getId());
        assertThat(lines).filteredOn(l -> l.getUnitId().equals(alt.getId()))
                .singleElement().satisfies(l -> assertThat(l.getBaseMultiplier()).isEqualByComparingTo("1000"));
    }

    @Test
    void product_savedWithCodeOnly_stillLinksUnitId() {
        UnitDto base = unitService.create(COMPANY, unitRequest("SEC", null, null));

        ProductDto request = productRequest("Kodla Gelen Urun");
        request.setUnit(base.getCode());

        ProductDto saved = productController.create(request);

        assertThat(saved.getUnitId()).isEqualTo(base.getId());
        assertThat(productRepository.findById(saved.getId()).orElseThrow().getUnitId()).isEqualTo(base.getId());
    }

    @Test
    void product_unknownUnitId_isRejected() {
        ProductDto request = productRequest("Hatali Birimli Urun");
        request.setUnitId(-12345L);

        assertThatThrownBy(() -> productController.create(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Birim bulunamadı");
    }

    @Test
    void product_unitNotInCatalog_isRejected() {
        ProductDto request = productRequest("Katalogda Olmayan Birim");
        request.setUnit("KATALOGDA-YOK");

        assertThatThrownBy(() -> productController.create(request))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void delete_isBlockedWhileProductUsesUnit() {
        UnitDto base = unitService.create(COMPANY, unitRequest("MIN", null, null));
        ProductDto request = productRequest("Silmeyi Engelleyen Urun");
        request.setUnitId(base.getId());
        productController.create(request);

        assertThatThrownBy(() -> unitService.delete(COMPANY, base.getId()))
                .isInstanceOf(DeleteBlockedException.class);
        assertThat(unitRepository.findById(base.getId())).isPresent();
    }

    @Test
    void delete_succeedsForUnusedUnit() {
        UnitDto unused = unitService.create(COMPANY, unitRequest("WEE", null, null));

        unitService.delete(COMPANY, unused.getId());

        assertThat(unitRepository.findById(unused.getId())).isEmpty();
    }
}
