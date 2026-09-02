package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.PermissionNode;
import com.serp.domain.user.User;
import com.serp.domain.user.UserPermissionOverride;
import com.serp.domain.user.UserRole;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.PermissionNodeRepository;
import com.serp.repository.PricingAuditLogRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserPermissionOverrideRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.pricing.PricingOverrideService;
import com.serp.web.PricingAdminController;
import com.serp.web.SalesInvoiceController;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import com.serp.web.dto.pricing.PricingAdminDtos.PricingAuditLogDto;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 6 - spec §7 "Manuel Fiyat Override ve Audit Log".
 *
 * <p>Gerçek PostgreSQL, {@code @Transactional} rollback. KAPSAM (GERÇEK assertion'lar):
 * <ul>
 *   <li>Sözleşme/liste fiyatını yetkisiz ({@code CAN_OVERRIDE_CONTRACT_PRICE} yok) ezme → 409,
 *       audit log YAZILMAZ.</li>
 *   <li>Yetkili override → {@code pricing_audit_logs}'a doğru (original, overridden, reason,
 *       user, document, line) iz kaydı.</li>
 *   <li>Minimum fiyat altında yetkisiz ({@code CAN_SELL_BELOW_MIN_PRICE} yok) → 409.</li>
 *   <li>ADMIN tüm kontrolleri geçer (fail-open) ama yine de audit'lenir.</li>
 *   <li>Override işareti yok / fiyat motor sonucuyla aynı → audit YAZILMAZ, yetki aranmaz.</li>
 *   <li>İz kaydı belge satırı silinip yeniden yaratılınca KIRILMAZ (FK cascade yok) + tekrar
 *       kaydetme aynı (original, overridden, reason) için iz kaydını ÇOĞALTMAZ.</li>
 *   <li>{@code GET /api/v1/pricing/audit-logs} belgeye göre kayıtları döner.</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class PricingOverrideFaz6IntegrationTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

    @Autowired SalesInvoiceController salesInvoiceController;
    @Autowired PricingAdminController pricingAdminController;
    @Autowired ProductRepository productRepository;
    @Autowired CommercialAgreementRepository agreementRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;
    @Autowired UserPermissionOverrideRepository userPermissionOverrideRepository;
    @Autowired PermissionNodeRepository permissionNodeRepository;
    @Autowired PricingAuditLogRepository auditLogRepository;
    @Autowired EntityManager em;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void override_contractPrice_withoutPermission_isBlocked_andNoAuditLog() {
        Product p = productWithAgreement("800.00", null);
        Customer c = customer();
        Warehouse w = warehouse();
        Long unauthorized = user(UserRole.SATIS_PERSONELI); // hiçbir override yetkisi yok
        authenticate(unauthorized);
        long auditBefore = auditLogRepository.count();

        assertThatThrownBy(() -> salesInvoiceController.create(
                invoiceDto(c, w, p, "2", "750.00", "Elle indirim")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("CAN_OVERRIDE_CONTRACT_PRICE");

        assertThat(auditLogRepository.count()).isEqualTo(auditBefore);
    }

    @Test
    void override_contractPrice_withPermission_writesFaithfulAuditLog() {
        Product p = productWithAgreement("800.00", null);
        Customer c = customer();
        Warehouse w = warehouse();
        Long authed = user(UserRole.SATIS_PERSONELI);
        grant(authed, PricingOverrideService.PERM_OVERRIDE_CONTRACT);
        authenticate(authed);

        InvoiceDto created = salesInvoiceController.create(invoiceDto(c, w, p, "2", "750.00", "Yıl sonu kampanyası"));
        em.flush();
        em.clear();

        List<com.serp.domain.pricing.PricingAuditLog> logs = auditLogRepository
                .findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(COMPANY, "SALES_INVOICE", created.getId());
        assertThat(logs).hasSize(1);
        com.serp.domain.pricing.PricingAuditLog log = logs.get(0);
        assertThat(log.getOriginalPrice()).isEqualByComparingTo("800.00"); // motor sözleşme fiyatı
        assertThat(log.getOverriddenPrice()).isEqualByComparingTo("750.00");
        assertThat(log.getReason()).isEqualTo("Yıl sonu kampanyası");
        assertThat(log.getUserId()).isEqualTo(authed);
        assertThat(log.getLineId()).isNotNull();
        assertThat(log.getCreatedAt()).isNotNull();
    }

    @Test
    void override_belowMinimumPrice_withoutPermission_isBlocked() {
        // Sözleşme YOK -> kaynak PRODUCT_CARD (1000); min satış fiyatı 900.
        Product p = product("1000.00");
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.saveAndFlush(p);
        Customer c = customer();
        Warehouse w = warehouse();
        Long authed = user(UserRole.SATIS_PERSONELI);
        grant(authed, PricingOverrideService.PERM_OVERRIDE_CONTRACT); // sözleşme yetkisi VAR, min yetkisi YOK
        authenticate(authed);

        assertThatThrownBy(() -> salesInvoiceController.create(
                invoiceDto(c, w, p, "1", "850.00", "Müşteri ısrarı")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("CAN_SELL_BELOW_MIN_PRICE");
    }

    @Test
    void override_adminBypassesAllChecks_butStillAudited() {
        Product p = productWithAgreement("800.00", "900.0000"); // sözleşme 800, min 900
        Customer c = customer();
        Warehouse w = warehouse();
        authenticate(user(UserRole.ADMIN));

        InvoiceDto created = salesInvoiceController.create(invoiceDto(c, w, p, "1", "500.00", "Hurda çıkışı - yönetim onaylı"));
        em.flush();

        assertThat(created.getId()).isNotNull();
        List<com.serp.domain.pricing.PricingAuditLog> logs = auditLogRepository
                .findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(COMPANY, "SALES_INVOICE", created.getId());
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getOverriddenPrice()).isEqualByComparingTo("500.00");
    }

    @Test
    void noOverride_flagFalse_priceMatchesEngine_noAuditNoPermission() {
        Product p = productWithAgreement("800.00", null);
        Customer c = customer();
        Warehouse w = warehouse();
        authenticate(user(UserRole.SATIS_PERSONELI)); // yetkisiz - ama override yok, sorun değil
        long before = auditLogRepository.count();

        InvoiceDto dto = invoiceDto(c, w, p, "3", "800.00", null);
        dto.getItems().get(0).setIsPriceOverridden(false);
        InvoiceDto created = salesInvoiceController.create(dto);
        em.flush();

        assertThat(created.getId()).isNotNull();
        assertThat(auditLogRepository.count()).isEqualTo(before);
    }

    @Test
    void overrideFlagTrue_butPriceEqualsReference_noAuditRow() {
        Product p = productWithAgreement("800.00", null);
        Customer c = customer();
        Warehouse w = warehouse();
        authenticate(user(UserRole.SATIS_PERSONELI));
        long before = auditLogRepository.count();

        // bayrak set ama fiyat = motor referansı (800) -> sapma yok -> iz kaydı yok, yetki aranmaz
        InvoiceDto created = salesInvoiceController.create(invoiceDto(c, w, p, "1", "800.00", "gereksiz gerekçe"));
        em.flush();

        assertThat(created.getId()).isNotNull();
        assertThat(auditLogRepository.count()).isEqualTo(before);
    }

    @Test
    void auditLog_isImmutable_acrossLineRecreation_andNotDuplicatedOnResave() {
        Product p = productWithAgreement("800.00", null);
        Customer c = customer();
        Warehouse w = warehouse();
        Long authed = user(UserRole.ADMIN);
        authenticate(authed);

        InvoiceDto created = salesInvoiceController.create(invoiceDto(c, w, p, "2", "700.00", "Toptan indirim"));
        em.flush();
        em.clear();
        long afterCreate = auditLogRepository.count();
        Long firstLogId = auditLogRepository
                .findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(COMPANY, "SALES_INVOICE", created.getId())
                .get(0).getId();

        // update: item'lar silinip yeniden yaratılır (yeni lineId) - aynı override.
        InvoiceDto upd = invoiceDto(c, w, p, "2", "700.00", "Toptan indirim");
        salesInvoiceController.update(created.getId(), upd);
        em.flush();
        em.clear();

        // KIRILMAZ: ilk iz kaydı hâlâ var (FK cascade yok); aynı (orijinal,override,gerekçe)
        // için TEKRAR yazılmadı (spam önleme).
        assertThat(auditLogRepository.findById(firstLogId)).isPresent();
        assertThat(auditLogRepository.count()).isEqualTo(afterCreate);
    }

    @Test
    void auditLogEndpoint_returnsRowsForDocument_withUserName() {
        Product p = productWithAgreement("800.00", null);
        Customer c = customer();
        Warehouse w = warehouse();
        Long authed = user(UserRole.ADMIN);
        authenticate(authed);

        InvoiceDto created = salesInvoiceController.create(invoiceDto(c, w, p, "1", "650.00", "Numune sonrası fiyat"));
        em.flush();
        em.clear();

        List<PricingAuditLogDto> dtos = pricingAdminController.auditLogs("SALES_INVOICE", created.getId());
        assertThat(dtos).hasSize(1);
        assertThat(dtos.get(0).getOverriddenPrice()).isEqualByComparingTo("650.00");
        assertThat(dtos.get(0).getReason()).isEqualTo("Numune sonrası fiyat");
        assertThat(dtos.get(0).getUserName()).isNotBlank();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void authenticate(Long userId) {
        UserRole role = userRepository.findById(userId).orElseThrow().getRole();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(userId, COMPANY, "faz6." + userId, role, 1L), "x", List.of()));
    }

    private Long user(UserRole role) {
        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("faz6.user." + (seq++));
        u.setFullName("FAZ6 " + role);
        u.setRole(role);
        return userRepository.saveAndFlush(u).getId();
    }

    private void grant(Long userId, String permKey) {
        PermissionNode node = permissionNodeRepository.findAll().stream()
                .filter(n -> permKey.equals(n.getKey()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("İzin düğümü yok (V83 uygulanmadı mı?): " + permKey));
        UserPermissionOverride o = new UserPermissionOverride();
        o.setUserId(userId);
        o.setPermissionId(node.getId());
        o.setGranted(true);
        userPermissionOverrideRepository.saveAndFlush(o);
    }

    private Product product(String salesPrice) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("F6-P-" + (seq++));
        p.setProductName("F6 Test Product");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    /** Ürün + o ürüne PRODUCT scope FIXED_PRICE sözleşme (CUSTOMER partyId = ilk müşteri
     * değil; sözleşme her müşteriye uyacak şekilde ALL_PRODUCTS yerine PRODUCT+partyId ile
     * kurulmaz - bunun yerine partyId'yi customer() ile aynı tutmak için sözleşmeyi
     * customer oluşturulduktan SONRA kurar). */
    private Product productWithAgreement(String fixedPrice, String minSalePrice) {
        Product p = product("1000.00"); // ürün kartı 1000, sözleşme fixedPrice
        if (minSalePrice != null) {
            p.setMinimumSalePrice(new BigDecimal(minSalePrice));
            productRepository.saveAndFlush(p);
        }
        pendingAgreementFixedPrice = fixedPrice;
        pendingAgreementProductId = p.getId();
        return p;
    }

    private String pendingAgreementFixedPrice;
    private Long pendingAgreementProductId;

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("F6-C-" + (seq++));
        c.setCompanyName("F6 Musteri");
        Customer saved = customerRepository.saveAndFlush(c);
        if (pendingAgreementFixedPrice != null) {
            CommercialAgreement a = new CommercialAgreement();
            a.setCompanyId(COMPANY);
            a.setAgreementNo("F6-AGR-" + (seq++));
            a.setVersion(1);
            a.setPartyType(AgreementPartyType.CUSTOMER);
            a.setPartyId(saved.getId());
            a.setCurrency("TRY");
            a.setPriority(100);
            a.setStatus(AgreementStatus.ACTIVE);
            a.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
            a.setValidTo(LocalDateTime.of(2030, 1, 1, 0, 0));
            CommercialAgreementRule r = new CommercialAgreementRule();
            r.setScopeType(RuleScopeType.PRODUCT);
            r.setScopeId(pendingAgreementProductId);
            r.setRuleType(PricingRuleType.FIXED_PRICE);
            r.setValue(new BigDecimal(pendingAgreementFixedPrice));
            r.setCalculationOrder(1);
            r.setIsActive(true);
            r.setMinimumQuantity(BigDecimal.ZERO);
            a.addRule(r);
            agreementRepository.saveAndFlush(a);
            pendingAgreementFixedPrice = null;
            pendingAgreementProductId = null;
        }
        return saved;
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("F6 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.saveAndFlush(w);
    }

    private InvoiceDto invoiceDto(Customer c, Warehouse w, Product p, String qty, String unitPrice, String overrideReason) {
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
        item.setIsPriceOverridden(overrideReason != null);
        item.setOverrideReason(overrideReason);
        dto.setItems(new java.util.ArrayList<>(List.of(item)));
        return dto;
    }
}
