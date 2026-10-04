package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.service.ProductCommerceService.AttributeDto;
import com.serp.service.ProductCommerceService.CommerceDto;
import com.serp.service.ProductCommerceService.RelationDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1a - ürün özellikleri, varyant grubu, ilişkili ürünler. */
@SpringBootTest
@Transactional
class ProductCommerceServiceTest {

    private static final Long COMPANY = 1L;
    private static final Long OTHER_COMPANY = 666L;

    @Autowired ProductCommerceService service;
    @Autowired ProductRepository products;

    private Product product(Long companyId) {
        Product p = new Product();
        p.setCompanyId(companyId);
        p.setStockCode("S1A-" + System.nanoTime());
        p.setProductName("Vitrin test ürünü");
        return products.save(p);
    }

    @Test
    void save_replacesFullList_andRoundTrips() {
        Product a = product(COMPANY);
        Product b = product(COMPANY);

        service.save(COMPANY, a.getId(), new CommerceDto(" Tişört-X ",
                List.of(new AttributeDto("Renk", "Kırmızı"), new AttributeDto("Beden", "M")),
                List.of(new RelationDto(b.getId(), "SIMILAR"), new RelationDto(b.getId(), "COMPLEMENTARY"))));
        CommerceDto saved = service.save(COMPANY, a.getId(), new CommerceDto("Tişört-X",
                List.of(new AttributeDto("Renk", "Mavi")), List.of(new RelationDto(b.getId(), "UPGRADE"))));

        assertThat(saved.variantGroup()).isEqualTo("Tişört-X");
        assertThat(saved.attributes()).containsExactly(new AttributeDto("Renk", "Mavi"));
        assertThat(saved.relations()).containsExactly(new RelationDto(b.getId(), "UPGRADE"));
        assertThat(service.save(COMPANY, a.getId(), new CommerceDto("", null, null)).variantGroup()).isNull();
    }

    @Test
    void save_rejectsInvalidInput() {
        Product a = product(COMPANY);
        Product foreign = product(OTHER_COMPANY);

        assertThatThrownBy(() -> service.save(COMPANY, a.getId(), new CommerceDto(null,
                List.of(new AttributeDto("Renk", "A"), new AttributeDto("renk", "B")), null)))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("tekrarlandı");
        assertThatThrownBy(() -> service.save(COMPANY, a.getId(), new CommerceDto(null,
                List.of(new AttributeDto("Renk", " ")), null))).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.save(COMPANY, a.getId(), new CommerceDto(null, null,
                List.of(new RelationDto(a.getId(), "SIMILAR"))))).hasMessageContaining("kendisiyle");
        assertThatThrownBy(() -> service.save(COMPANY, a.getId(), new CommerceDto(null, null,
                List.of(new RelationDto(a.getId() + 1_000_000, "SIMILAR"))))).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.save(COMPANY, a.getId(), new CommerceDto(null, null,
                List.of(new RelationDto(foreign.getId(), "SIMILAR"))))).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.save(COMPANY, a.getId(), new CommerceDto(null, null,
                List.of(new RelationDto(product(COMPANY).getId(), "BOGUS"))))).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void otherCompanyCannotReadOrWrite() {
        Product foreign = product(OTHER_COMPANY);
        assertThatThrownBy(() -> service.get(COMPANY, foreign.getId())).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.save(COMPANY, foreign.getId(), new CommerceDto("g", null, null)))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
