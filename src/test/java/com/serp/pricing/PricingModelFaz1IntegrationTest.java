package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PriceList;
import com.serp.domain.pricing.PriceListItem;
import com.serp.domain.pricing.PricingAuditLog;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PriceListStatus;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.pricing.PricingEnums.TierEvaluationScope;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CommercialAgreementRuleRepository;
import com.serp.repository.PriceListItemRepository;
import com.serp.repository.PriceListRepository;
import com.serp.repository.PricingAuditLogRepository;
import com.serp.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 - "Pricing & Contract Engine" FAZ 1 (DB migration + modeller).
 *
 * <p>Gerçek PostgreSQL, {@code @Transactional} rollback. {@code ddl-auto: validate} olduğundan
 * Spring context'in AÇILABİLMESİ zaten "her entity, V80 şemasındaki gerçek kolonla eşleşiyor"
 * anlamına gelir - buna EK olarak her tablo için CRUD, enum STRING round-trip, cascade,
 * unique constraint, soft-delete filtreleri ve repository sorguları GERÇEK assertion'larla
 * doğrulanır (mock YOK).
 */
@SpringBootTest
@Transactional
class PricingModelFaz1IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired PriceListRepository priceListRepository;
    @Autowired PriceListItemRepository priceListItemRepository;
    @Autowired CommercialAgreementRepository agreementRepository;
    @Autowired CommercialAgreementRuleRepository ruleRepository;
    @Autowired PricingAuditLogRepository auditLogRepository;
    @Autowired ProductRepository productRepository;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate jdbc;

    // ── §3.1 / §3.2  price_lists + price_list_items ────────────────────────────

    @Test
    void priceList_persists_withEnumRoundTrip_andSoftDeleteFilter() {
        PriceList pl = priceListRepository.save(newList("PRC-FAZ1-A", PriceType.SALES, PriceListStatus.ACTIVE));
        flushClear();

        PriceList reloaded = priceListRepository.findByIdAndCompanyIdAndIsDeletedFalse(pl.getId(), COMPANY).orElseThrow();
        assertThat(reloaded.getPriceType()).isEqualTo(PriceType.SALES);
        assertThat(reloaded.getStatus()).isEqualTo(PriceListStatus.ACTIVE);
        assertThat(reloaded.getPriority()).isEqualTo(10);
        assertThat(reloaded.getCurrency()).isEqualTo("TRY");

        // enum DB'de STRING olarak yazılmış mı (native sorgu)
        String rawType = jdbc.queryForObject(
                "SELECT price_type FROM price_lists WHERE id = ?", String.class, pl.getId());
        assertThat(rawType).isEqualTo("SALES");

        // soft delete -> findBy...IsDeletedFalse artık bulamaz
        reloaded.setIsDeleted(true);
        priceListRepository.save(reloaded);
        flushClear();
        assertThat(priceListRepository.findByIdAndCompanyIdAndIsDeletedFalse(pl.getId(), COMPANY)).isEmpty();
        assertThat(priceListRepository.findById(pl.getId())).isPresent(); // fiziksel kayıt durur
    }

    @Test
    void priceList_uniqueCodePerCompany_isEnforced() {
        priceListRepository.saveAndFlush(newList("PRC-FAZ1-DUP", PriceType.SALES, PriceListStatus.DRAFT));
        assertThatThrownBy(() -> priceListRepository.saveAndFlush(newList("PRC-FAZ1-DUP", PriceType.PURCHASE, PriceListStatus.DRAFT)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void priceListItems_quantityTiers_persistWithNullableMax_andQueryByListAndProduct() {
        PriceList pl = priceListRepository.save(newList("PRC-FAZ1-TIER", PriceType.SALES, PriceListStatus.ACTIVE));
        Product p = product("PLI-FAZ1", "1000");

        PriceListItem t1 = item(pl.getId(), p.getId(), "1", "9", "1000.0000");
        PriceListItem t2 = item(pl.getId(), p.getId(), "10", "99", "950.5000");
        PriceListItem t3 = item(pl.getId(), p.getId(), "100", null, "880.0000"); // üst sınırsız
        t3.setUnit("KOLI");
        priceListItemRepository.saveAll(List.of(t1, t2, t3));
        flushClear();

        List<PriceListItem> items = priceListItemRepository.findByPriceListIdOrderByProductIdAscMinimumQuantityAsc(pl.getId());
        assertThat(items).hasSize(3);
        assertThat(items.get(0).getMinimumQuantity()).isEqualByComparingTo("1");
        assertThat(items.get(0).getMaximumQuantity()).isEqualByComparingTo("9");
        assertThat(items.get(2).getMaximumQuantity()).isNull();
        assertThat(items.get(2).getUnit()).isEqualTo("KOLI");
        assertThat(items.get(1).getUnitPrice()).isEqualByComparingTo("950.5000");

        assertThat(priceListItemRepository.findByPriceListIdInAndProductId(List.of(pl.getId()), p.getId())).hasSize(3);
        assertThat(priceListItemRepository.countByPriceListId(pl.getId())).isEqualTo(3);
    }

    // ── §3.3 / §3.4  commercial_agreements + rules ────────────────────────────

    @Test
    void agreement_withRuleMatrix_cascadePersistsAndOrphanRemovalDeletes() {
        CommercialAgreement agr = newAgreement("AGR-FAZ1-0001", 1, AgreementPartyType.CUSTOMER, 999L, AgreementStatus.ACTIVE);
        agr.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.DISCOUNT_PERCENT, "10", 1));
        agr.addRule(rule(RuleScopeType.CATEGORY, 5L, PricingRuleType.DISCOUNT_PERCENT, "5", 2));
        CommercialAgreementRule tier = rule(RuleScopeType.PRODUCT, 7L, PricingRuleType.QUANTITY_TIER, "8", 3);
        tier.setMinimumQuantity(new BigDecimal("100"));
        tier.setMaximumQuantity(new BigDecimal("499"));
        tier.setTierEvaluationScope(TierEvaluationScope.DOCUMENT_LEVEL);
        agr.addRule(tier);

        CommercialAgreement saved = agreementRepository.save(agr);
        flushClear();

        CommercialAgreement reloaded = agreementRepository.findByIdAndCompanyIdAndIsDeletedFalse(saved.getId(), COMPANY).orElseThrow();
        assertThat(reloaded.getRules()).hasSize(3);
        assertThat(reloaded.getStatus()).isEqualTo(AgreementStatus.ACTIVE);
        assertThat(reloaded.getPartyType()).isEqualTo(AgreementPartyType.CUSTOMER);

        CommercialAgreementRule reloadedTier = reloaded.getRules().stream()
                .filter(r -> r.getRuleType() == PricingRuleType.QUANTITY_TIER).findFirst().orElseThrow();
        assertThat(reloadedTier.getMinimumQuantity()).isEqualByComparingTo("100");
        assertThat(reloadedTier.getMaximumQuantity()).isEqualByComparingTo("499");
        assertThat(reloadedTier.getTierEvaluationScope()).isEqualTo(TierEvaluationScope.DOCUMENT_LEVEL);
        assertThat(reloadedTier.getScopeType()).isEqualTo(RuleScopeType.PRODUCT);

        long ruleId = reloadedTier.getId();
        // orphanRemoval: koleksiyondan çıkar -> DB'den silinmeli
        reloaded.getRules().removeIf(r -> r.getRuleType() == PricingRuleType.QUANTITY_TIER);
        agreementRepository.save(reloaded);
        flushClear();
        assertThat(ruleRepository.findById(ruleId)).isEmpty();
        assertThat(ruleRepository.findByAgreementId(saved.getId())).hasSize(2);

        // ON DELETE CASCADE: sözleşme fiziksel silinince tüm kurallar da gitmeli
        agreementRepository.deleteById(saved.getId());
        flushClear();
        assertThat(ruleRepository.findByAgreementId(saved.getId())).isEmpty();
    }

    @Test
    void agreement_versioning_highestVersionQuery_andExistsCheck() {
        agreementRepository.save(newAgreement("AGR-FAZ1-VER", 1, AgreementPartyType.CUSTOMER, 1L, AgreementStatus.EXPIRED));
        agreementRepository.save(newAgreement("AGR-FAZ1-VER", 2, AgreementPartyType.CUSTOMER, 1L, AgreementStatus.ACTIVE));
        flushClear();

        CommercialAgreement latest = agreementRepository
                .findFirstByCompanyIdAndAgreementNoAndIsDeletedFalseOrderByVersionDesc(COMPANY, "AGR-FAZ1-VER")
                .orElseThrow();
        assertThat(latest.getVersion()).isEqualTo(2);
        assertThat(latest.getStatus()).isEqualTo(AgreementStatus.ACTIVE);
        assertThat(agreementRepository.existsByCompanyIdAndAgreementNoAndVersionAndIsDeletedFalse(COMPANY, "AGR-FAZ1-VER", 1)).isTrue();
        assertThat(agreementRepository.existsByCompanyIdAndAgreementNoAndVersionAndIsDeletedFalse(COMPANY, "AGR-FAZ1-VER", 9)).isFalse();
    }

    @Test
    void agreement_versioning_uniqueOnCompanyNoVersion_isEnforced() {
        agreementRepository.saveAndFlush(newAgreement("AGR-FAZ1-DUPV", 2, AgreementPartyType.CUSTOMER, 1L, AgreementStatus.ACTIVE));
        assertThatThrownBy(() ->
                        agreementRepository.saveAndFlush(newAgreement("AGR-FAZ1-DUPV", 2, AgreementPartyType.CUSTOMER, 1L, AgreementStatus.DRAFT)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void agreement_candidateQuery_filtersByPartyAndStatus() {
        agreementRepository.save(newAgreement("AGR-FAZ1-Q1", 1, AgreementPartyType.CUSTOMER, 555L, AgreementStatus.ACTIVE));
        agreementRepository.save(newAgreement("AGR-FAZ1-Q2", 1, AgreementPartyType.CUSTOMER, 555L, AgreementStatus.SUSPENDED));
        agreementRepository.save(newAgreement("AGR-FAZ1-Q3", 1, AgreementPartyType.SUPPLIER, 555L, AgreementStatus.ACTIVE));
        agreementRepository.save(newAgreement("AGR-FAZ1-Q4", 1, AgreementPartyType.CUSTOMER, 777L, AgreementStatus.ACTIVE));
        flushClear();

        List<CommercialAgreement> active = agreementRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndStatusAndIsDeletedFalse(
                        COMPANY, AgreementPartyType.CUSTOMER, 555L, AgreementStatus.ACTIVE);
        assertThat(active).hasSize(1);
        assertThat(active.get(0).getAgreementNo()).isEqualTo("AGR-FAZ1-Q1");
    }

    // ── §6  Product minimum fiyat / marj / kit stratejisi kolonları ────────────

    @Test
    void product_pricingColumns_persist() {
        Product p = product("PROD-FAZ1-MIN", "500");
        p.setMinimumSalePrice(new BigDecimal("420.0000"));
        p.setMinimumPurchasePrice(new BigDecimal("300.0000"));
        p.setMinimumMarginPercent(new BigDecimal("12.5000"));
        p.setKitPricingStrategy("COMPONENT_LEVEL");
        productRepository.save(p);
        flushClear();

        Product reloaded = productRepository.findById(p.getId()).orElseThrow();
        assertThat(reloaded.getMinimumSalePrice()).isEqualByComparingTo("420.0000");
        assertThat(reloaded.getMinimumPurchasePrice()).isEqualByComparingTo("300.0000");
        assertThat(reloaded.getMinimumMarginPercent()).isEqualByComparingTo("12.5000");
        assertThat(reloaded.getKitPricingStrategy()).isEqualTo("COMPONENT_LEVEL");

        // default (migration): mevcut / yeni ürünlerde HEADER_LEVEL
        Product def = product("PROD-FAZ1-DEF", "10");
        productRepository.save(def);
        flushClear();
        assertThat(productRepository.findById(def.getId()).orElseThrow().getKitPricingStrategy()).isEqualTo("HEADER_LEVEL");
    }

    // ── §7  pricing_audit_logs ────────────────────────────────────────────────

    @Test
    void pricingAuditLog_persistsAndQueriesByDocument() {
        PricingAuditLog log = new PricingAuditLog();
        log.setCompanyId(COMPANY);
        log.setDocumentType("SALES_INVOICE");
        log.setDocumentId(123L);
        log.setLineId(456L);
        log.setUserId(1L);
        log.setOriginalPrice(new BigDecimal("855.0000"));
        log.setOverriddenPrice(new BigDecimal("900.0000"));
        log.setReason("Müşteri özel talebi - yönetici onayı");
        auditLogRepository.save(log);
        flushClear();

        List<PricingAuditLog> byDoc = auditLogRepository
                .findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(COMPANY, "SALES_INVOICE", 123L);
        assertThat(byDoc).hasSize(1);
        assertThat(byDoc.get(0).getOriginalPrice()).isEqualByComparingTo("855.0000");
        assertThat(byDoc.get(0).getOverriddenPrice()).isEqualByComparingTo("900.0000");
        assertThat(byDoc.get(0).getReason()).contains("yönetici onayı");
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void flushClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private PriceList newList(String code, PriceType type, PriceListStatus status) {
        PriceList pl = new PriceList();
        pl.setCompanyId(COMPANY);
        pl.setCode(code);
        pl.setName("Test " + code);
        pl.setPriceType(type);
        pl.setStatus(status);
        pl.setValidFrom(LocalDateTime.now().minusDays(1));
        pl.setValidTo(LocalDateTime.now().plusYears(1));
        return pl;
    }

    private PriceListItem item(Long listId, Long productId, String minQ, String maxQ, String price) {
        PriceListItem i = new PriceListItem();
        i.setPriceListId(listId);
        i.setProductId(productId);
        i.setMinimumQuantity(new BigDecimal(minQ));
        i.setMaximumQuantity(maxQ == null ? null : new BigDecimal(maxQ));
        i.setUnitPrice(new BigDecimal(price));
        i.setCurrency("TRY");
        return i;
    }

    private CommercialAgreement newAgreement(
            String no, int version, AgreementPartyType partyType, Long partyId, AgreementStatus status) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo(no);
        a.setVersion(version);
        a.setPartyType(partyType);
        a.setPartyId(partyId);
        a.setCurrency("TRY");
        a.setValidFrom(LocalDateTime.now().minusDays(10));
        a.setValidTo(LocalDateTime.now().plusYears(1));
        a.setStatus(status);
        return a;
    }

    private CommercialAgreementRule rule(RuleScopeType scope, Long scopeId, PricingRuleType type, String value, int order) {
        CommercialAgreementRule r = new CommercialAgreementRule();
        r.setScopeType(scope);
        r.setScopeId(scopeId);
        r.setRuleType(type);
        r.setValue(new BigDecimal(value));
        r.setCalculationOrder(order);
        r.setIsActive(true);
        return r;
    }

    private Product product(String code, String price) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode(code);
        p.setProductName("Test " + code);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(price));
        p.setPurchasePrice(new BigDecimal(price));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }
}
