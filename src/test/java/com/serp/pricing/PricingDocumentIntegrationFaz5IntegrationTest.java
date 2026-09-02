package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.SalesInvoiceService;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.pricing.PricingEngine;
import com.serp.web.ReturnController;
import com.serp.web.SalesInvoiceController;
import com.serp.web.dto.CreditNoteDto;
import com.serp.web.dto.CreditNoteItemDto;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import com.serp.web.dto.ReturnPrefillDto;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 5 - Belge satırı entegrasyonu ve pricing snapshot kalıcılığı.
 *
 * <p>Gerçek PostgreSQL, {@code @Transactional} rollback. KAPSAM (GERÇEK assertion'lar):
 * <ul>
 *   <li>Engine, spec §5'e uyan {@code pricing_snapshot} JSON'unu üretir (yapı + alanlar +
 *       {@code adjustments} dizisi + zaman damgası hariç determinizm).</li>
 *   <li>{@code invoice_items} tablosuna 13 snapshot alanı + {@code jsonb} sütunu yazılır ve
 *       geri okunur; {@code jsonb ->> 'final_price'} native operatörü ile doğrulanır.</li>
 *   <li><b>RULE-002</b>: onaylanmış faturanın snapshot'ı ve net fiyatı YENİDEN HESAPLANMAZ
 *       (onay öncesi/sonrası byte-bazında aynı JSON).</li>
 *   <li><b>RULE-002/RULE-003</b>: yuvarlama parametresi onay sonrası değişse bile saklanan
 *       snapshot dondurulmuş kalır (engine'in taze çıktısı değişir, belge değişmez).</li>
 *   <li><b>RULE-007</b> (manuel override): override alanları DTO + mapper katmanında tam
 *       tur atar.</li>
 *   <li><b>RULE-006</b>: iade belgesi orijinal faturanın DONMUŞ fiyatını devralır, Pricing
 *       Engine'i ÇAĞIRMAZ; iade birim fiyatı orijinali AŞAMAZ.</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class PricingDocumentIntegrationFaz5IntegrationTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

    @SpyBean PricingEngine engine;
    @Autowired SalesInvoiceController salesInvoiceController;
    @Autowired ReturnController returnController;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired CommercialAgreementRepository agreementRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired EntityManager em;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private final ObjectMapper om = new ObjectMapper();
    private long seq = System.nanoTime() % 100000;
    private Long userId;

    @BeforeEach
    void authenticate() {
        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("faz5.admin." + (seq++));
        u.setFullName("FAZ5 Admin");
        u.setRole(UserRole.ADMIN);
        userId = userRepository.save(u).getId();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(userId, COMPANY, u.getUsername(), UserRole.ADMIN, 1L), "x", List.of()));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void engineSnapshot_jsonStructureMatchesSpec5_andIsDeterministicIgnoringTimestamp() throws Exception {
        Product p = product("1000.00");
        CommercialAgreement a = agreement("F5-SNAP", 601L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "800.00", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "10", 2));
        agreementRepository.saveAndFlush(a);

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "3", 601L));

        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("720.00"); // 800 - %10
        assertThat(r.getPricingSnapshot()).isNotBlank();

        JsonNode s = om.readTree(r.getPricingSnapshot());
        assertThat(Instant.parse(s.get("calculated_at").asText())).isNotNull();
        assertThat(new BigDecimal(s.get("base_price").asText())).isEqualByComparingTo("800");
        assertThat(new BigDecimal(s.get("final_price").asText())).isEqualByComparingTo("720.00");
        assertThat(new BigDecimal(s.get("raw_unit_price").asText())).isEqualByComparingTo("720");
        assertThat(s.get("currency").asText()).isEqualTo("TRY");
        assertThat(new BigDecimal(s.get("exchange_rate").asText())).isEqualByComparingTo("1");
        assertThat(s.get("price_source_type").asText()).isEqualTo("COMMERCIAL_AGREEMENT");
        assertThat(s.get("agreement_id").asLong()).isEqualTo(a.getId());
        assertThat(s.get("agreement_version").asInt()).isEqualTo(1);
        assertThat(s.get("applied_rule_summary").asText()).isNotBlank();

        JsonNode adj = s.get("adjustments");
        assertThat(adj).hasSize(1);
        assertThat(adj.get(0).get("type").asText()).isEqualTo("AGREEMENT_DISCOUNT");
        assertThat(new BigDecimal(adj.get(0).get("rate").asText())).isEqualByComparingTo("10");
        assertThat(new BigDecimal(adj.get(0).get("amount").asText())).isEqualByComparingTo("80"); // 800 * %10

        // RULE-003: zaman damgası hariç aynı girdi -> byte-bazında aynı snapshot.
        LineResult r2 = engine.calculate(COMPANY, line(p.getId(), "3", 601L));
        assertThat(stripCalculatedAt(r2.getPricingSnapshot())).isEqualTo(stripCalculatedAt(r.getPricingSnapshot()));
    }

    @Test
    void invoiceItemSnapshot_persistsToJsonbColumn_andReloads() {
        Product p = product("1000.00");
        CommercialAgreement a = agreement("F5-PERSIST", 602L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "800.00", 1));
        agreementRepository.saveAndFlush(a);
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "4", 602L));

        Warehouse w = warehouse();
        Customer c = customer(602L);
        Invoice inv = invoice(c, w);
        InvoiceItem item = rawItem(inv, p, "4", "800.00");
        applySnapshot(item, r, false, null, null);
        inv.getItems().add(item);
        Long invId = invoiceRepository.saveAndFlush(inv).getId();
        em.clear();

        InvoiceItem re = invoiceRepository.findById(invId).orElseThrow().getItems().get(0);
        assertThat(re.getBaseUnitPrice()).isEqualByComparingTo(r.getBaseUnitPrice());
        assertThat(re.getNetUnitPrice()).isEqualByComparingTo("800.00");
        assertThat(re.getPricingCurrency()).isEqualTo("TRY");
        assertThat(re.getExchangeRate()).isEqualByComparingTo("1");
        assertThat(re.getPriceSourceType()).isEqualTo("COMMERCIAL_AGREEMENT");
        assertThat(re.getAgreementId()).isEqualTo(a.getId());
        assertThat(re.getAgreementVersion()).isEqualTo(1);
        assertThat(re.getIsPriceOverridden()).isFalse();
        assertThat(re.getPricingSnapshot()).contains("\"final_price\"");

        // jsonb sütununun GERÇEKTEN jsonb olduğunu native ->> operatörü ile doğrula.
        Object finalPrice = em.createNativeQuery(
                        "select pricing_snapshot ->> 'final_price' from invoice_items where id = :id")
                .setParameter("id", re.getId())
                .getSingleResult();
        assertThat(new BigDecimal(finalPrice.toString())).isEqualByComparingTo("800.00");
        Object srcType = em.createNativeQuery(
                        "select pricing_snapshot ->> 'price_source_type' from invoice_items where id = :id")
                .setParameter("id", re.getId())
                .getSingleResult();
        assertThat(srcType).isEqualTo("COMMERCIAL_AGREEMENT");
    }

    @Test
    void rule002_approvingInvoice_doesNotRecalculateOrMutateSnapshot() {
        Product p = product("1000.00");
        p.setCurrentStock(new BigDecimal("100"));
        productRepository.saveAndFlush(p);
        CommercialAgreement a = agreement("F5-RULE002", 603L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "750.00", 1));
        agreementRepository.saveAndFlush(a);
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "2", 603L));

        InvoiceDto created = salesInvoiceController.create(
                invoiceDto(customer(603L), warehouse(), p, "2", "750.00", dto -> applySnapshotDto(dto, r, false, null, null)));
        Long invId = created.getId();
        em.flush();
        em.clear();

        InvoiceItem before = invoiceRepository.findById(invId).orElseThrow().getItems().get(0);
        String snapshotBefore = before.getPricingSnapshot();
        BigDecimal netBefore = before.getNetUnitPrice();
        BigDecimal baseBefore = before.getBaseUnitPrice();
        assertThat(snapshotBefore).isNotBlank();
        em.clear();

        salesInvoiceService.approve(invId, userId);
        em.flush();
        em.clear();

        Invoice approved = invoiceRepository.findById(invId).orElseThrow();
        assertThat(approved.getStatus()).isEqualTo(DocumentStatus.APPROVED);
        InvoiceItem after = approved.getItems().get(0);
        assertThat(after.getPricingSnapshot()).isEqualTo(snapshotBefore); // byte-bazında AYNI
        assertThat(after.getNetUnitPrice()).isEqualByComparingTo(netBefore);
        assertThat(after.getBaseUnitPrice()).isEqualByComparingTo(baseBefore);
        assertThat(after.getAgreementId()).isEqualTo(a.getId());
    }

    @Test
    void rule002_storedSnapshotFrozen_evenAfterRoundingParamChange() throws Exception {
        setParam("PRICING_PRICE_SCALE", "2");
        Product p = product("1000.00");
        p.setCurrentStock(new BigDecimal("100"));
        productRepository.saveAndFlush(p);
        CommercialAgreement a = agreement("F5-FROZEN", 604L, 100);
        // FIXED 100 sonra %33.3333 -> raw 66.666700, final (scale 2) = 66.67
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "100.0000", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "33.3333", 2));
        agreementRepository.saveAndFlush(a);

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", 604L));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("66.67");

        InvoiceDto created = salesInvoiceController.create(
                invoiceDto(customer(604L), warehouse(), p, "1", "66.67", dto -> applySnapshotDto(dto, r, false, null, null)));
        Long invId = created.getId();
        salesInvoiceService.approve(invId, userId);
        em.flush();
        em.clear();

        // Onay SONRASI yuvarlama parametresi değişir - engine'in TAZE çıktısı değişir...
        setParam("PRICING_PRICE_SCALE", "4");
        LineResult fresh = engine.calculate(COMPANY, line(p.getId(), "1", 604L));
        assertThat(fresh.getNetUnitPrice()).isEqualByComparingTo("66.6667");

        // ...ama belgeye DONMUŞ snapshot AYNI kalır (RULE-002 geriye dönük yeniden hesap YOK).
        InvoiceItem stored = invoiceRepository.findById(invId).orElseThrow().getItems().get(0);
        assertThat(stored.getNetUnitPrice()).isEqualByComparingTo("66.67");
        JsonNode s = om.readTree(stored.getPricingSnapshot());
        assertThat(new BigDecimal(s.get("final_price").asText())).isEqualByComparingTo("66.67");
    }

    @Test
    void rule007_manualOverrideFields_roundTripThroughDtoAndMapper() throws Exception {
        Product p = product("1000.00");
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.saveAndFlush(p);

        LineInput in = line(p.getId(), "1", 605L);
        in.setManualUnitPrice(new BigDecimal("650.00"));
        in.setOverrideReason("Müdür onayı - stok eritme");
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getPriceSourceType()).isEqualTo("MANUAL_OVERRIDE");

        InvoiceDto created = salesInvoiceController.create(invoiceDto(customer(605L), warehouse(), p, "1", "650.00",
                dto -> applySnapshotDto(dto, r, true, "Müdür onayı - stok eritme", userId)));
        em.flush();
        em.clear();

        InvoiceDto reloaded = salesInvoiceController.get(created.getId()).getBody();
        assertThat(reloaded).isNotNull();
        InvoiceItemDto item = reloaded.getItems().get(0);
        assertThat(item.getIsPriceOverridden()).isTrue();
        assertThat(item.getOverrideReason()).isEqualTo("Müdür onayı - stok eritme");
        assertThat(item.getOverrideUserId()).isEqualTo(userId);
        assertThat(item.getPriceSourceType()).isEqualTo("MANUAL_OVERRIDE");
        assertThat(item.getNetUnitPrice()).isEqualByComparingTo("650.00");
        JsonNode s = om.readTree(item.getPricingSnapshot());
        assertThat(s.get("price_source_type").asText()).isEqualTo("MANUAL_OVERRIDE");
    }

    @Test
    void rule006_returnDocument_inheritsFrozenInvoicePrice_withoutInvokingEngine() {
        Product p = product("1000.00"); // ürün kartı 1000
        p.setCurrentStock(new BigDecimal("100"));
        productRepository.saveAndFlush(p);
        CommercialAgreement a = agreement("F5-RULE006", 606L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "800.00", 1));
        agreementRepository.saveAndFlush(a);
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "5", 606L)); // sözleşme 800

        Customer c = customer(606L);
        Warehouse w = warehouse();
        InvoiceDto created = salesInvoiceController.create(
                invoiceDto(c, w, p, "5", "800.00", dto -> applySnapshotDto(dto, r, false, null, null)));
        Long invId = created.getId();
        salesInvoiceService.approve(invId, userId);
        em.flush();
        em.clear();

        clearInvocations(engine);

        // prefill orijinal faturanın DONMUŞ birim fiyatını verir (1000 ürün kartını DEĞİL).
        ReturnPrefillDto pre = returnController.prefill("SALES", invId);
        assertThat(pre.getItems()).hasSize(1);
        assertThat(pre.getItems().get(0).getUnitPrice()).isEqualByComparingTo("800.00");

        // İnherit edilen fiyatla iade -> geçerli.
        CreditNoteDto ok = returnController.create(creditNoteDto(invId, c, w, p, "2", "800.00"));
        assertThat(ok.getId()).isNotNull();
        assertThat(ok.getGrandTotal()).isGreaterThan(BigDecimal.ZERO);

        // İade akışı Pricing Engine'i HİÇ çağırmadı.
        verify(engine, never()).calculate(any(), any());
        verify(engine, never()).calculateBatch(any(), any());

        // Orijinali AŞAN iade birim fiyatı -> RULE-006 reddeder (en sonda: @Transactional
        // controller metodundan fırlayan istisna dış test transaction'ını rollback-only işaretler).
        assertThatThrownBy(() -> returnController.create(creditNoteDto(invId, c, w, p, "1", "1200.00")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private String stripCalculatedAt(String json) throws Exception {
        JsonNode n = om.readTree(json);
        ((com.fasterxml.jackson.databind.node.ObjectNode) n).remove("calculated_at");
        return om.writeValueAsString(n);
    }

    private LineInput line(Long productId, String qty, Long partyId) {
        LineInput l = new LineInput();
        l.setLineRef("L");
        l.setProductId(productId);
        l.setQuantity(new BigDecimal(qty));
        l.setPriceType("SALES");
        l.setPartyType("CUSTOMER");
        l.setPartyId(partyId);
        l.setDocumentDate(DATE);
        return l;
    }

    private Product product(String salesPrice) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("F5-P-" + (seq++));
        p.setProductName("F5 Test Product");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private CommercialAgreement agreement(String no, Long partyId, int priority) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo(no + "-" + (seq++));
        a.setVersion(1);
        a.setPartyType(AgreementPartyType.CUSTOMER);
        a.setPartyId(partyId);
        a.setCurrency("TRY");
        a.setPriority(priority);
        a.setStatus(AgreementStatus.ACTIVE);
        a.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        a.setValidTo(LocalDateTime.of(2030, 1, 1, 0, 0));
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
        r.setMinimumQuantity(BigDecimal.ZERO);
        return r;
    }

    private Customer customer(Long id) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("F5-C-" + (seq++));
        c.setCompanyName("F5 Musteri");
        return customerRepository.saveAndFlush(c);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("F5 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.saveAndFlush(w);
    }

    private Invoice invoice(Customer c, Warehouse w) {
        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("F5-FAT-" + (seq++));
        inv.setCustomerId(c.getId());
        inv.setWarehouseId(w.getId());
        inv.setInvoiceDate(DATE);
        inv.setSource(com.serp.domain.common.DocumentSource.STANDARD);
        inv.setInvoiceProfile("TEMEL_FATURA");
        inv.setInvoiceType("SATIS");
        inv.setNetTotal(BigDecimal.ZERO);
        inv.setVatTotal(BigDecimal.ZERO);
        inv.setGrandTotal(BigDecimal.ZERO);
        inv.setCreatedAt(LocalDateTime.now());
        return inv;
    }

    private InvoiceItem rawItem(Invoice inv, Product p, String qty, String unitPrice) {
        InvoiceItem item = new InvoiceItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal(qty).multiply(new BigDecimal(unitPrice)).multiply(new BigDecimal("1.20")));
        item.setInvoice(inv);
        return item;
    }

    private void applySnapshot(InvoiceItem item, LineResult r, boolean overridden, String reason, Long overrideUserId) {
        item.setBaseUnitPrice(r.getBaseUnitPrice());
        item.setNetUnitPrice(r.getNetUnitPrice());
        item.setPricingCurrency(r.getCurrency());
        item.setExchangeRate(r.getExchangeRate());
        item.setPriceSourceType(r.getPriceSourceType());
        item.setPriceSourceId(r.getPriceSourceId());
        item.setPriceRuleId(r.getPriceRuleId());
        item.setAgreementId(r.getAgreementId());
        item.setAgreementVersion(r.getAgreementVersion());
        item.setIsPriceOverridden(overridden);
        item.setOverrideReason(reason);
        item.setOverrideUserId(overrideUserId);
        item.setPricingSnapshot(r.getPricingSnapshot());
    }

    private void applySnapshotDto(InvoiceItemDto dto, LineResult r, boolean overridden, String reason, Long overrideUserId) {
        dto.setBaseUnitPrice(r.getBaseUnitPrice());
        dto.setNetUnitPrice(r.getNetUnitPrice());
        dto.setPricingCurrency(r.getCurrency());
        dto.setExchangeRate(r.getExchangeRate());
        dto.setPriceSourceType(r.getPriceSourceType());
        dto.setPriceSourceId(r.getPriceSourceId());
        dto.setPriceRuleId(r.getPriceRuleId());
        dto.setAgreementId(r.getAgreementId());
        dto.setAgreementVersion(r.getAgreementVersion());
        dto.setIsPriceOverridden(overridden);
        dto.setOverrideReason(reason);
        dto.setOverrideUserId(overrideUserId);
        dto.setPricingSnapshot(r.getPricingSnapshot());
    }

    private InvoiceDto invoiceDto(Customer c, Warehouse w, Product p, String qty, String unitPrice,
            java.util.function.Consumer<InvoiceItemDto> itemCustomizer) {
        InvoiceDto dto = new InvoiceDto();
        dto.setCompanyId(COMPANY);
        dto.setCustomerId(c.getId());
        dto.setWarehouseId(w.getId());
        dto.setInvoiceDate(DATE);
        dto.setPaymentType("CREDIT");
        dto.setInvoiceProfile("TEMEL_FATURA");
        dto.setInvoiceType("SATIS");
        dto.setCurrency("TRY");
        InvoiceItemDto item = new InvoiceItemDto();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setVatRate(new BigDecimal("20"));
        itemCustomizer.accept(item);
        dto.setItems(new java.util.ArrayList<>(List.of(item)));
        return dto;
    }

    private CreditNoteDto creditNoteDto(Long originalInvoiceId, Customer c, Warehouse w, Product p, String qty, String unitPrice) {
        CreditNoteDto dto = new CreditNoteDto();
        dto.setDirection("SALES");
        dto.setOriginalInvoiceId(originalInvoiceId);
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(c.getId());
        dto.setWarehouseId(w.getId());
        dto.setCreditNoteDate(DATE);
        dto.setReason("Hasarlı ürün");
        CreditNoteItemDto item = new CreditNoteItemDto();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setVatRate(new BigDecimal("20"));
        dto.setItems(new java.util.ArrayList<>(List.of(item)));
        return dto;
    }

    private void setParam(String key, String value) {
        SystemParameter sp = systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).orElseGet(() -> {
            SystemParameter n = new SystemParameter();
            n.setCompanyId(COMPANY);
            n.setParamKey(key);
            n.setModule("SYSTEM");
            n.setDataType(ParameterDataType.STRING);
            return n;
        });
        sp.setParamValue(value);
        systemParameterRepository.saveAndFlush(sp);
    }
}
