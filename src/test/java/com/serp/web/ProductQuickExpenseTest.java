package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.web.dto.ProductDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. ISLETME_KURULUM_BULGULARI.md madde 42 - saf hizmet şirketinde "serbest kalem": kategori +
 * açıklama ile stoksuz ürün bulunur/açılır (mevcut kategori-hesap eşleştirmesi DEĞİŞMEDEN kullanılır). */
@SpringBootTest
@Transactional
class ProductQuickExpenseTest {

    private static final Long COMPANY = 1L;

    @Autowired ProductController productController;
    @Autowired com.serp.repository.CategoryRepository categoryRepository;

    private void authAsCompanyUser() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new com.serp.security.AuthenticatedPrincipal(1L, COMPANY, "admin", com.serp.domain.user.UserRole.ADMIN, 0L),
                "x", java.util.List.of()));
    }

    @Test
    void quickExpense_createsServiceProduct_andReusesOnSecondCall() {
        authAsCompanyUser();
        var category = new com.serp.domain.inventory.Category();
        category.setCompanyId(COMPANY);
        category.setName("Genel Giderler");
        var savedCategory = categoryRepository.save(category);

        ProductDto first = productController.quickExpense(
                new ProductController.QuickExpenseRequest(savedCategory.getId(), "Ofis Kirası - Eylül"));
        assertThat(first.getId()).isNotNull();
        assertThat(first.getTrackingType()).isEqualTo("NONE");

        ProductDto second = productController.quickExpense(
                new ProductController.QuickExpenseRequest(savedCategory.getId(), "ofis kirası - eylül"));
        assertThat(second.getId()).isEqualTo(first.getId());
    }
}
