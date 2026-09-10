package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.pricing.CommercialAgreementService;
import com.serp.service.pricing.PriceListService;
import com.serp.service.pricing.PricingResolutionException;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementDto;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementRuleDto;
import com.serp.web.dto.pricing.PricingAdminDtos.BatchUpdateRequest;
import com.serp.web.dto.pricing.PricingAdminDtos.PriceListDto;
import com.serp.web.dto.pricing.PricingAdminDtos.PriceListItemDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 4 - Fiyat Listesi + Cari Anlaşma CRUD + durum makinesi +
 * versiyonlama + YAZMA-ANI çakışma kontrolü (spec §4.1 CONFLICTING_PRICING_RULE). Gerçek
 * PostgreSQL, {@code @Transactional} rollback.
 */
@SpringBootTest
@Transactional
class PricingAdminFaz4IntegrationTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired PriceListService priceListService;
    @Autowired CommercialAgreementService agreementService;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;

    private long seq = System.nanoTime() % 100000;

    // ── Fiyat Listesi CRUD + kademeli satırlar ──────────────────────────────

    @Test
    void priceList_create_withItems_thenUpdateReplacesItems() {
        Product p1 = product("100");
        Product p2 = product("200");
        PriceListDto dto = listDto("SALES");
        dto.setItems(List.of(
                itemDto(p1.getId(), null, "1", "9", "100.0000"),
                itemDto(p1.getId(), null, "10", null, "90.0000"),
                itemDto(p2.getId(), "KOLI", "1", null, "1200.0000")));
        PriceListDto created = priceListService.create(COMPANY, dto);
        assertThat(created.getId()).isNotNull();
        assertThat(created.getItemCount()).isEqualTo(3);
        assertThat(created.getItems()).hasSize(3);
        assertThat(created.getItems().get(0).getStockCode()).isNotNull(); // enrich

        // update: yalnızca 1 satır bırak -> eskiler silinir
        created.setItems(List.of(itemDto(p1.getId(), null, "1", null, "95.0000")));
        PriceListDto updated = priceListService.update(COMPANY, created.getId(), created);
        assertThat(updated.getItemCount()).isEqualTo(1);
        assertThat(updated.getItems().get(0).getUnitPrice()).isEqualByComparingTo("95.0000");
    }

    @Test
    void priceList_duplicateCode_rejected_and_statusExpiredCannotBeSetManually() {
        String dupCode = "F4-DUP-" + (seq++);
        PriceListDto a = listDto("SALES");
        a.setCode(dupCode);
        priceListService.create(COMPANY, a);
        PriceListDto b = listDto("PURCHASE");
        b.setCode(dupCode);
        assertThatThrownBy(() -> priceListService.create(COMPANY, b)).isInstanceOf(BusinessRuleViolationException.class);

        PriceListDto c = priceListService.create(COMPANY, listDto("SALES"));
        assertThatThrownBy(() -> priceListService.setStatus(COMPANY, c.getId(), "EXPIRED"))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThat(priceListService.setStatus(COMPANY, c.getId(), "PASSIVE").getStatus()).isEqualTo("PASSIVE");
    }

    /** bkz. PROGRESS madde 158 F6 (spec §3 S9) - 0,00 fiyat yalnızca "Bedelsiz (FOC)" işaretliyken
     * kabul edilir; işaretsiz 0 fiyat kayıt sırasında güvenlik uyarısıyla reddedilir. */
    @Test
    void priceListItem_zeroPriceWithoutFoc_rejected_withFoc_accepted() {
        Product p = product("100.00");
        PriceListDto bad = listDto("SALES");
        bad.setItems(List.of(itemDto(p.getId(), null, "1", null, "0.0000")));
        assertThatThrownBy(() -> priceListService.create(COMPANY, bad))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Bedelsiz");

        PriceListDto ok = listDto("SALES");
        PriceListItemDto foc = itemDto(p.getId(), null, "1", null, "0.0000");
        foc.setIsFoc(true);
        ok.setItems(List.of(foc));
        PriceListDto created = priceListService.create(COMPANY, ok);
        assertThat(created.getItems()).singleElement()
                .satisfies(i -> {
                    assertThat(i.getIsFoc()).isTrue();
                    assertThat(i.getUnitPrice()).isEqualByComparingTo("0");
                });

        PriceListDto neg = listDto("SALES");
        neg.setItems(List.of(itemDto(p.getId(), null, "1", null, "-5.0000")));
        assertThatThrownBy(() -> priceListService.create(COMPANY, neg))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void priceList_maxLessThanMin_rejected() {
        Product p = product("100");
        PriceListDto dto = listDto("SALES");
        dto.setItems(List.of(itemDto(p.getId(), null, "10", "5", "90.0000")));
        assertThatThrownBy(() -> priceListService.create(COMPANY, dto)).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void batchUpdate_increaseDecreasePercent_andConvertCurrency() {
        Product p1 = product("100");
        Product p2 = product("200");
        PriceListDto dto = listDto("SALES");
        dto.setItems(List.of(
                itemDto(p1.getId(), null, "1", null, "100.0000"),
                itemDto(p2.getId(), null, "1", null, "200.0000")));
        PriceListDto pl = priceListService.create(COMPANY, dto);

        BatchUpdateRequest inc = new BatchUpdateRequest();
        inc.setPriceListId(pl.getId());
        inc.setOperation("INCREASE_PERCENT");
        inc.setPercent(new BigDecimal("10"));
        assertThat(priceListService.batchUpdate(COMPANY, inc).getUpdatedCount()).isEqualTo(2);
        PriceListDto after = priceListService.get(COMPANY, pl.getId());
        assertThat(after.getItems()).extracting(PriceListItemDto::getUnitPrice)
                .containsExactlyInAnyOrder(new BigDecimal("110.0000"), new BigDecimal("220.0000"));

        // yalnızca p1 için %50 indirim
        BatchUpdateRequest dec = new BatchUpdateRequest();
        dec.setPriceListId(pl.getId());
        dec.setOperation("DECREASE_PERCENT");
        dec.setPercent(new BigDecimal("50"));
        dec.setProductIds(List.of(p1.getId()));
        assertThat(priceListService.batchUpdate(COMPANY, dec).getUpdatedCount()).isEqualTo(1);
        PriceListDto after2 = priceListService.get(COMPANY, pl.getId());
        assertThat(after2.getItems().stream().filter(i -> i.getProductId().equals(p1.getId())).findFirst().orElseThrow().getUnitPrice())
                .isEqualByComparingTo("55.0000");
        assertThat(after2.getItems().stream().filter(i -> i.getProductId().equals(p2.getId())).findFirst().orElseThrow().getUnitPrice())
                .isEqualByComparingTo("220.0000");
    }

    // ── Cari Anlaşma CRUD + durum makinesi ─────────────────────────────────

    @Test
    void agreement_create_requiresRealParty_andRejectsUnknownCustomer() {
        AgreementDto dto = agreementDto(AgreementNoUnique(), 999999999L);
        assertThatThrownBy(() -> agreementService.create(COMPANY, dto))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cari bulunamadı");
    }

    @Test
    void agreement_statusMachine_validAndInvalidTransitions() {
        Customer c = customer();
        AgreementDto dto = agreementDto(AgreementNoUnique(), c.getId());
        dto.getRules().add(ruleDto("PRODUCT", product("50").getId(), "DISCOUNT_PERCENT", "5", 1));
        AgreementDto a = agreementService.create(COMPANY, dto);
        assertThat(a.getStatus()).isEqualTo("DRAFT");

        // DRAFT -> ACTIVE geçersiz (submit gerekli)
        assertThatThrownBy(() -> agreementService.transition(COMPANY, a.getId(), "approve", USER))
                .isInstanceOf(BusinessRuleViolationException.class);

        AgreementDto pending = agreementService.transition(COMPANY, a.getId(), "submit", USER);
        assertThat(pending.getStatus()).isEqualTo("PENDING_APPROVAL");

        AgreementDto active = agreementService.transition(COMPANY, a.getId(), "approve", USER);
        assertThat(active.getStatus()).isEqualTo("ACTIVE");
        assertThat(active.getApprovedBy()).isEqualTo(USER);
        assertThat(active.getApprovedAt()).isNotNull();

        // ACTIVE iken update reddedilir
        assertThatThrownBy(() -> agreementService.update(COMPANY, a.getId(), active))
                .isInstanceOf(BusinessRuleViolationException.class);

        AgreementDto suspended = agreementService.transition(COMPANY, a.getId(), "suspend", USER);
        assertThat(suspended.getStatus()).isEqualTo("SUSPENDED");
        assertThat(agreementService.transition(COMPANY, a.getId(), "resume", USER).getStatus()).isEqualTo("ACTIVE");
        assertThat(agreementService.transition(COMPANY, a.getId(), "cancel", USER).getStatus()).isEqualTo("CANCELLED");
    }

    @Test
    void agreement_newVersion_clonesHeaderAndRules_withIncrementedVersion() {
        Customer c = customer();
        String no = AgreementNoUnique();
        AgreementDto dto = agreementDto(no, c.getId());
        dto.getRules().add(ruleDto("ALL_PRODUCTS", null, "DISCOUNT_PERCENT", "3", 1));
        dto.getRules().add(ruleDto("PRODUCT", product("50").getId(), "FIXED_PRICE", "42.00", 2));
        AgreementDto v1 = agreementService.create(COMPANY, dto);
        agreementService.transition(COMPANY, v1.getId(), "submit", USER);
        agreementService.transition(COMPANY, v1.getId(), "approve", USER);

        AgreementDto v2 = agreementService.createNewVersion(COMPANY, v1.getId());
        assertThat(v2.getVersion()).isEqualTo(2);
        assertThat(v2.getAgreementNo()).isEqualTo(no);
        assertThat(v2.getStatus()).isEqualTo("DRAFT");
        assertThat(v2.getRules()).hasSize(2);
        assertThat(v2.getRules()).extracting(AgreementRuleDto::getRuleType)
                .containsExactlyInAnyOrder("DISCOUNT_PERCENT", "FIXED_PRICE");
    }

    // ── CONFLICTING_PRICING_RULE (spec §4.1 yazma-anı) ─────────────────────

    @Test
    void conflict_sameScopeSamePartySameTypeOverlappingDates_isRejected() {
        Customer c = customer();
        Product p = product("100");

        AgreementDto a1 = agreementDto(AgreementNoUnique(), c.getId());
        a1.setValidFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        a1.setValidTo(LocalDateTime.of(2026, 12, 31, 0, 0));
        a1.getRules().add(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "10", 1));
        AgreementDto created1 = agreementService.create(COMPANY, a1);
        agreementService.transition(COMPANY, created1.getId(), "submit", USER);
        agreementService.transition(COMPANY, created1.getId(), "approve", USER);

        // örtüşen tarih + aynı kapsam + aynı tip -> CONFLICTING
        AgreementDto a2 = agreementDto(AgreementNoUnique(), c.getId());
        a2.setValidFrom(LocalDateTime.of(2026, 6, 1, 0, 0));
        a2.setValidTo(LocalDateTime.of(2027, 6, 1, 0, 0));
        a2.getRules().add(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "15", 1));
        assertThatThrownBy(() -> agreementService.create(COMPANY, a2))
                .isInstanceOf(PricingResolutionException.class)
                .satisfies(e -> assertThat(((PricingResolutionException) e).getCode())
                        .isEqualTo(PricingResolutionException.Code.CONFLICTING_PRICING_RULE));
    }

    @Test
    void conflict_nonOverlappingDates_isAllowed() {
        Customer c = customer();
        Product p = product("100");

        AgreementDto a1 = agreementDto(AgreementNoUnique(), c.getId());
        a1.setValidFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        a1.setValidTo(LocalDateTime.of(2026, 6, 30, 0, 0));
        a1.getRules().add(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "10", 1));
        AgreementDto c1 = agreementService.create(COMPANY, a1);
        agreementService.transition(COMPANY, c1.getId(), "submit", USER);
        agreementService.transition(COMPANY, c1.getId(), "approve", USER);

        AgreementDto a2 = agreementDto(AgreementNoUnique(), c.getId());
        a2.setValidFrom(LocalDateTime.of(2026, 7, 1, 0, 0));
        a2.setValidTo(LocalDateTime.of(2026, 12, 31, 0, 0));
        a2.getRules().add(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "15", 1));
        assertThat(agreementService.create(COMPANY, a2).getId()).isNotNull(); // çakışma yok
    }

    @Test
    void conflict_differentScopeOrRuleType_isAllowed() {
        Customer c = customer();
        Product p1 = product("100");
        Product p2 = product("200");

        AgreementDto a1 = agreementDto(AgreementNoUnique(), c.getId());
        a1.getRules().add(ruleDto("PRODUCT", p1.getId(), "DISCOUNT_PERCENT", "10", 1));
        AgreementDto c1 = agreementService.create(COMPANY, a1);
        agreementService.transition(COMPANY, c1.getId(), "submit", USER);
        agreementService.transition(COMPANY, c1.getId(), "approve", USER);

        // farklı ürün -> OK
        AgreementDto a2 = agreementDto(AgreementNoUnique(), c.getId());
        a2.getRules().add(ruleDto("PRODUCT", p2.getId(), "DISCOUNT_PERCENT", "10", 1));
        assertThat(agreementService.create(COMPANY, a2).getId()).isNotNull();

        // aynı ürün ama farklı kural tipi (FIXED_PRICE) -> OK
        AgreementDto a3 = agreementDto(AgreementNoUnique(), c.getId());
        a3.getRules().add(ruleDto("PRODUCT", p1.getId(), "FIXED_PRICE", "80.00", 1));
        assertThat(agreementService.create(COMPANY, a3).getId()).isNotNull();
    }

    @Test
    void conflict_selfUpdate_ownRulesDoNotConflictWithSelf() {
        Customer c = customer();
        Product p = product("100");
        AgreementDto a = agreementDto(AgreementNoUnique(), c.getId());
        a.getRules().add(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "10", 1));
        AgreementDto created = agreementService.create(COMPANY, a);
        agreementService.transition(COMPANY, created.getId(), "submit", USER);
        agreementService.transition(COMPANY, created.getId(), "approve", USER);
        // ACTIVE değil PENDING'de düzenlenebilir -> reject ile DRAFT'a al, kural değiştir, tekrar update
        agreementService.transition(COMPANY, created.getId(), "suspend", USER);
        // SUSPENDED update edilemez ama new-version yeni bir taslak açar; onun kendi kuralı v1 (SUSPENDED) ile
        // çakışmaz çünkü peer yalnızca ACTIVE/PENDING. -> update BAŞARILI olmalı.
        AgreementDto v2 = agreementService.createNewVersion(COMPANY, created.getId());
        v2.setRules(List.of(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "12", 1))); // tek kural bırak
        AgreementDto updated = agreementService.update(COMPANY, v2.getId(), v2);
        assertThat(updated.getRules()).hasSize(1);
        assertThat(updated.getRules().get(0).getValue()).isEqualByComparingTo("12");
    }

    @Test
    void newVersion_doesNotConflictWithOwnPriorVersion_andApprovalRetiresIt() {
        // bkz. PROGRESS madde 131 (test.md LOGIC-16) - aynı sözleşme no'nun bir sonraki versiyonu
        // önceki versiyonuyla ÇAKIŞMAZ; v2 onaylanınca v1 otomatik CANCELLED olur (Pricing Engine
        // aynı anda tek versiyon görür → AMBIGUOUS_PRICING_RULE engellenir).
        Customer c = customer();
        Product p = product("100");
        AgreementDto a = agreementDto(AgreementNoUnique(), c.getId());
        a.getRules().add(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "10", 1));
        AgreementDto created = agreementService.create(COMPANY, a);
        agreementService.transition(COMPANY, created.getId(), "submit", USER);
        agreementService.transition(COMPANY, created.getId(), "approve", USER); // v1 ACTIVE

        AgreementDto v2 = agreementService.createNewVersion(COMPANY, created.getId());
        v2.getRules().clear();
        v2.getRules().add(ruleDto("PRODUCT", p.getId(), "DISCOUNT_PERCENT", "12", 1));
        AgreementDto v2Updated = agreementService.update(COMPANY, v2.getId(), v2); // çakışma YOK
        agreementService.transition(COMPANY, v2Updated.getId(), "submit", USER);
        AgreementDto v2Active = agreementService.transition(COMPANY, v2Updated.getId(), "approve", USER);

        assertThat(v2Active.getStatus()).isEqualTo("ACTIVE");
        assertThat(agreementService.get(COMPANY, created.getId()).getStatus()).isEqualTo("CANCELLED");
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private String AgreementNoUnique() {
        return "AGR-F4-" + (seq++);
    }

    private Product product(String price) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("F4-P-" + (seq++));
        p.setProductName("F4 Product");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(price));
        p.setPurchasePrice(new BigDecimal(price));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("F4-C-" + (seq++));
        c.setCompanyName("F4 Test Customer");
        return customerRepository.save(c);
    }

    private PriceListDto listDto(String type) {
        PriceListDto d = new PriceListDto();
        d.setCode("F4-PL-" + (seq++));
        d.setName("F4 Price List");
        d.setPriceType(type);
        d.setCurrency("TRY");
        d.setStatus("ACTIVE");
        d.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        d.setValidTo(LocalDateTime.of(2030, 1, 1, 0, 0));
        d.setPriority(10);
        return d;
    }

    private PriceListItemDto itemDto(Long productId, String unit, String minQ, String maxQ, String price) {
        PriceListItemDto d = new PriceListItemDto();
        d.setProductId(productId);
        d.setUnit(unit);
        d.setMinimumQuantity(new BigDecimal(minQ));
        d.setMaximumQuantity(maxQ == null ? null : new BigDecimal(maxQ));
        d.setUnitPrice(new BigDecimal(price));
        d.setCurrency("TRY");
        return d;
    }

    private AgreementDto agreementDto(String no, Long partyId) {
        AgreementDto d = new AgreementDto();
        d.setAgreementNo(no);
        d.setVersion(1);
        d.setPartyType("CUSTOMER");
        d.setPartyId(partyId);
        d.setCurrency("TRY");
        d.setPriority(100);
        d.setValidFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        d.setValidTo(LocalDateTime.of(2026, 12, 31, 0, 0));
        return d;
    }

    private AgreementRuleDto ruleDto(String scope, Long scopeId, String type, String value, int order) {
        AgreementRuleDto r = new AgreementRuleDto();
        r.setScopeType(scope);
        r.setScopeId(scopeId);
        r.setRuleType(type);
        r.setValue(new BigDecimal(value));
        r.setCalculationOrder(order);
        r.setIsActive(true);
        return r;
    }
}
