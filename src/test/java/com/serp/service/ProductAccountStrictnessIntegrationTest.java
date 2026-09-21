package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.user.UserRole;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductAccountMappingRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.ProductController;
import com.serp.web.dto.ProductAccountMappingDto;
import com.serp.web.dto.ProductDto;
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
 * Muhasebe Hesap Tanımları - Aşama 1: ürün kartı "Muhasebe Hesap Bağlantısı" alanları Stok Hesap
 * Bağlantısı listesine yazılır; bağlantısı olmayan ürünle yevmiye üreten belge onayı ENGELLENİR
 * (kod içi 153.01/KDV formülüne sessiz düşme yok). GERÇEK (sıkı) politika ile çalışır.
 */
@SpringBootTest(properties = "serp.test.strict-accounting=true")
@Transactional
class ProductAccountStrictnessIntegrationTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired ProductController productController;
    @Autowired ProductAccountMappingService mappingService;
    @Autowired ProductAccountMappingRepository mappingRepository;
    @Autowired StockVoucherService voucherService;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    @BeforeEach
    void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new com.serp.security.AuthenticatedPrincipal(1L, COMPANY, "acct.test.user", UserRole.ADMIN, 0L),
                "x", List.of()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private ProductDto productRequest(String name) {
        ProductDto dto = new ProductDto();
        dto.setProductName(name + " " + (seq++));
        dto.setPurchasePrice(BigDecimal.TEN);
        dto.setSalesPrice(new BigDecimal("15"));
        dto.setPurchaseVatRate(new BigDecimal("20"));
        dto.setSalesVatRate(new BigDecimal("20"));
        return dto;
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("ACCT Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }

    private StockVoucher approveOpening(Long productId, Warehouse w) {
        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.OPENING);
        draft.setDirection("IN");
        draft.setWarehouseId(w.getId());
        StockVoucherItem it = new StockVoucherItem();
        it.setProductId(productId);
        it.setQuantity(new BigDecimal("5"));
        it.setUnitCost(new BigDecimal("10"));
        return voucherService.approve(COMPANY, voucherService.create(COMPANY, USER, draft, List.of(it)).getId(), USER);
    }

    @Test
    void productForm_accountFields_createMappingRows_andReadBack() {
        ProductDto request = productRequest("Hesapli Urun");
        request.setStockAccountCode("153.90");
        request.setSalesAccountCode("600.01");

        ProductDto saved = productController.create(request);

        assertThat(saved.getStockAccountCode()).isEqualTo("153.90");
        assertThat(saved.getSalesAccountCode()).isEqualTo("600.01");
        assertThat(saved.getCogsAccountCode()).isNull();
        var rows = mappingRepository.findByCompanyIdOrderByIdDesc(COMPANY).stream()
                .filter(m -> m.getDimensionType() == ProductAccountMappingDimensionType.URUN
                        && m.getDimensionValueId().equals(saved.getId()))
                .toList();
        assertThat(rows).extracting(m -> m.getBaseCode()).containsExactlyInAnyOrder("153", "600");
    }

    @Test
    void productForm_blankField_removesMapping_nullKeepsIt() {
        ProductDto request = productRequest("Kaldirilan Urun");
        request.setStockAccountCode("153.90");
        ProductDto saved = productController.create(request);

        // null = alan gönderilmedi -> mevcut korunur
        ProductDto keep = productRequest("x");
        keep.setProductName(saved.getProductName());
        keep.setStockCode(saved.getStockCode());
        assertThat(productController.update(saved.getId(), keep).getBody().getStockAccountCode()).isEqualTo("153.90");

        // boş metin = bağlantı kaldırılır
        ProductDto clear = productRequest("x");
        clear.setProductName(saved.getProductName());
        clear.setStockCode(saved.getStockCode());
        clear.setStockAccountCode("");
        assertThat(productController.update(saved.getId(), clear).getBody().getStockAccountCode()).isNull();
    }

    @Test
    void productForm_unknownAccount_isRejected() {
        ProductDto request = productRequest("Hatali Hesap");
        request.setStockAccountCode("999.99");

        assertThatThrownBy(() -> productController.create(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("hesap planında bulunamadı");
    }

    @Test
    void openingVoucher_withoutAccountMapping_isBlocked() {
        ProductDto saved = productController.create(productRequest("Baglantisiz Urun"));
        Warehouse w = warehouse();

        assertThatThrownBy(() -> approveOpening(saved.getId(), w))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("hesap bağlantısı tanımlı değil")
                .hasMessageContaining(saved.getProductName());
    }

    @Test
    void openingVoucher_usesTheProductsOwnStockAccount() {
        ProductDto request = productRequest("Baglantili Urun");
        request.setStockAccountCode("153.90");
        ProductDto saved = productController.create(request);
        Warehouse w = warehouse();

        StockVoucher approved = approveOpening(saved.getId(), w);

        JournalEntry e = journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow();
        assertThat(e.getLines()).anyMatch(l -> "153.90".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("50")) == 0);
    }

    @Test
    void categoryMapping_alsoSatisfiesTheRequirement() {
        var category = new com.serp.domain.inventory.Category();
        category.setCompanyId(COMPANY);
        category.setName("ACCT Kategori " + (seq++));
        category.setStatus(true);
        category.setIsDeleted(false);
        category = categoryRepository.save(category);
        ProductAccountMappingDto map = new ProductAccountMappingDto();
        map.setDimensionType(ProductAccountMappingDimensionType.URUN_KATEGORISI);
        map.setDimensionValueId(category.getId());
        map.setBaseCode("153");
        map.setTargetAccountCode("153.90");
        mappingService.create(COMPANY, map);

        ProductDto request = productRequest("Kategorili Urun");
        request.setCategoryId(category.getId());
        ProductDto saved = productController.create(request);

        StockVoucher approved = approveOpening(saved.getId(), warehouse());
        assertThat(approved.getJournalEntryId()).isNotNull();
    }

    @Autowired com.serp.repository.CategoryRepository categoryRepository;

    @Test
    void unusedProductRow_isNotCreatedForProductsWithoutFields() {
        ProductDto saved = productController.create(productRequest("Alansiz Urun"));

        assertThat(mappingService.accountCodesForProduct(COMPANY, saved.getId())).isEmpty();
    }
}
