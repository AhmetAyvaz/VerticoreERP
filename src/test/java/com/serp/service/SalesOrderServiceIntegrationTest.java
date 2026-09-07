package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 129 - Sipariş modülü 7 kritik bug/gap düzeltmesi + Kilit (Lock) regresyon
 * testleri. Gerçek PostgreSQL, {@code @Transactional} rollback.
 *
 * <p>KAPSAM: BUG-1 (cari/ürün referans bütünlüğü), BUG-2 (pasif depoya rezervasyon engeli),
 * BUG-5 (optimistic lock), BUG-6 (KDV beyaz listesi); KİLİT: cari/muhasebe izolasyonu (014/015/082),
 * stok izolasyonu (036/037), KDV snapshot koruması (110), numaratör benzersizliği (087/106).
 */
@SpringBootTest
@Transactional
class SalesOrderServiceIntegrationTest {

    private static final Long COMPANY = 1L;
    private static final Long FOREIGN_COMPANY = 9_999_999L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired SalesOrderToDeliveryNoteService salesOrderToDeliveryNoteService;
    @Autowired SalesOrderToInvoiceService salesOrderToInvoiceService;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired StockMovementRepository stockMovementRepository;
    @Autowired EntityManager entityManager;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;
    @Autowired com.serp.service.pricing.CampaignService campaignService;

    /** bkz. test.md WARNING-2 - siparişten dönüşen faturaya SEPET (BASKET) kampanyası uygulanır. */
    @Test
    void basketCampaign_appliedOnOrderToInvoiceConversion() {
        Customer c = customer("MUS-KMP-B");
        Product p = product("URN-KMP-B");
        Warehouse w = warehouse();

        var dto = new com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto();
        dto.setCode("OTI-BASKET-" + System.nanoTime());
        dto.setName("Sepet %10 / 5000");
        dto.setCampaignType("BASKET");
        dto.setStartDate(java.time.LocalDateTime.now().minusDays(1));
        dto.setEndDate(java.time.LocalDateTime.now().plusDays(1));
        dto.setPriority(1);
        var cond = new com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto();
        cond.setMinAmount(new BigDecimal("5000"));
        dto.setConditions(java.util.List.of(cond));
        var rw = new com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto();
        rw.setDiscountRate(new BigDecimal("10"));
        dto.setRewards(java.util.List.of(rw));
        campaignService.create(COMPANY, dto);

        // 100 adet × 100 TL = 10.000 net (eşik 5.000 aşılır) → %10 sepet indirimi = 1.000
        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "100", "100"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        Invoice inv = salesOrderToInvoiceService.convert(COMPANY, 1L, order.getId(), null);
        assertThat(inv.getBasketCampaignDiscountAmount()).isEqualByComparingTo("1000.00");
        assertThat(inv.getBasketCampaignId()).isNotNull();
        assertThat(inv.getNetTotal()).isEqualByComparingTo("9000.00");   // 10.000 - 1.000
        assertThat(inv.getVatTotal()).isEqualByComparingTo("1800.00");   // 2.000 × 0.9
    }

    private void boundary() {
        entityManager.flush();
        entityManager.clear();
    }

    private void mockIntegrator() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    // ═══════════════════════════════ BUG-1 · referans bütünlüğü ═══════════════════════════════

    @Test
    void bug1_create_withSoftDeletedCustomer_isRejected() {
        Customer c = customer("MUS-SD-1");
        c.setIsDeleted(true);
        customerRepository.saveAndFlush(c);
        Product p = product("URN-SD-1");
        Warehouse w = warehouse();

        assertThatThrownBy(() -> salesOrderService.create(COMPANY, 1L, order(c, w, p, "5", "10")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Müşteri bulunamadı");
        assertThat(salesOrderRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(COMPANY)
                .stream().anyMatch(o -> c.getId().equals(o.getCustomerId()))).isFalse();
    }

    @Test
    void bug1_create_withForeignCompanyCustomer_isRejected() {
        Customer c = customer("MUS-FC-1");
        Product p = product("URN-FC-1");
        Warehouse w = warehouse();
        // FOREIGN_COMPANY token'ıyla, COMPANY'ye ait müşteri id'si → guard reddeder.
        assertThatThrownBy(() -> salesOrderService.create(FOREIGN_COMPANY, 1L, order(c, w, p, "5", "10")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("bu şirkete ait değil");
    }

    @Test
    void bug1_create_withSoftDeletedProduct_isRejected() {
        Customer c = customer("MUS-SDP-1");
        Product p = product("URN-SDP-1");
        p.setIsDeleted(true);
        productRepository.saveAndFlush(p);
        Warehouse w = warehouse();

        assertThatThrownBy(() -> salesOrderService.create(COMPANY, 1L, order(c, w, p, "5", "10")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Ürün bulunamadı");
    }

    // ═══════════════════════════════ BUG-2 · pasif depo ═══════════════════════════════

    @Test
    void bug2_approve_withInactiveWarehouse_isRejected_andNoReservation() {
        Customer c = customer("MUS-WH-1");
        Product p = product("URN-WH-1");
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "7", "10"));
        salesOrderService.submitForApproval(COMPANY, order.getId());

        // depo, onaydan hemen önce pasife çekilir
        w.setIsActive(false);
        warehouseRepository.saveAndFlush(w);
        boundary();

        assertThatThrownBy(() -> salesOrderService.approve(COMPANY, order.getId()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Pasif depoya");
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("0");
        assertThat(salesOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.PENDING_APPROVAL);
    }

    // ═══════════════════════════════ BUG-6 · KDV beyaz listesi ═══════════════════════════════

    @Test
    void bug6_create_withInvalidVatRate_isRejected() {
        Customer c = customer("MUS-VAT-1");
        Product p = product("URN-VAT-1");
        Warehouse w = warehouse();
        SalesOrder draft = order(c, w, p, "1", "100");
        draft.getItems().get(0).setVatRate(new BigDecimal("37")); // mevzuat dışı

        assertThatThrownBy(() -> salesOrderService.create(COMPANY, 1L, draft))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Geçersiz KDV oranı");
    }

    @Test
    void bug6_create_withAllowedVatRate_succeeds() {
        Customer c = customer("MUS-VAT-2");
        Product p = product("URN-VAT-2");
        Warehouse w = warehouse();
        SalesOrder draft = order(c, w, p, "1", "100");
        draft.getItems().get(0).setVatRate(new BigDecimal("10"));

        SalesOrder saved = salesOrderService.create(COMPANY, 1L, draft);
        assertThat(saved.getItems().get(0).getVatRate()).isEqualByComparingTo("10");
    }

    // ═══════════════════════════════ BUG-5 · optimistic lock ═══════════════════════════════

    @Test
    void bug5_staleWrite_afterConcurrentVersionBump_throwsOptimisticLock() {
        Customer c = customer("MUS-LOCK-1");
        Product p = product("URN-LOCK-1");
        Warehouse w = warehouse();
        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "3", "10"));
        boundary();

        SalesOrder stale = salesOrderRepository.findById(order.getId()).orElseThrow();
        // başka bir işlemin commit'ini taklit et: DB'deki version'ı elle arttır
        entityManager.createNativeQuery("UPDATE sales_orders SET version = version + 1 WHERE id = :id")
                .setParameter("id", order.getId())
                .executeUpdate();

        stale.setNotes("bayat yazım");
        assertThatThrownBy(() -> salesOrderRepository.saveAndFlush(stale))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    // ═══════════════════════════ KİLİT · cari + muhasebe izolasyonu (014/015/082) ═══════════

    @Test
    void lock_approve_doesNotChangeCustomerBalance_norPostAnyJournalEntry() {
        Customer c = customer("MUS-ISO-1");
        BigDecimal balanceBefore = nz(c.getBalance());
        long journalCountBefore = journalEntryRepository.count();
        Product p = product("URN-ISO-1");
        Warehouse w = warehouse();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "10", "50"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        assertThat(nz(customerRepository.findById(c.getId()).orElseThrow().getBalance()))
                .isEqualByComparingTo(balanceBefore);
        assertThat(journalEntryRepository.count()).isEqualTo(journalCountBefore);
    }

    // ═══════════════════════════ KİLİT · stok izolasyonu (036/037) ═══════════════════════════

    @Test
    void lock_approve_doesNotTouchCurrentStockOrMovements_onlyReserves() {
        Customer c = customer("MUS-ISO-2");
        Product p = product("URN-ISO-2"); // currentStock 100
        Warehouse w = warehouse();
        long movementsBefore = stockMovementRepository.count();

        SalesOrder order = salesOrderService.create(COMPANY, 1L, order(c, w, p, "25", "50"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        Product after = fresh(p.getId());
        assertThat(after.getCurrentStock()).isEqualByComparingTo("100"); // DEĞİŞMEDİ
        assertThat(after.getQtyReserved()).isEqualByComparingTo("25");   // yalnız rezervasyon
        assertThat(stockMovementRepository.count()).isEqualTo(movementsBefore); // hiç hareket yok
    }

    // ═══════════════════════════ KİLİT · KDV snapshot koruması (110) ═════════════════════════

    @Test
    void lock_vatRateSnapshot_survivesProductVatChange_throughInvoiceConversion() {
        mockIntegrator();
        Customer c = customer("MUS-SNAP-1");
        Product p = product("URN-SNAP-1");
        p.setSalesVatRate(new BigDecimal("10"));
        productRepository.saveAndFlush(p);
        Warehouse w = warehouse();

        SalesOrder draft = order(c, w, p, "4", "100");
        draft.getItems().get(0).setVatRate(new BigDecimal("10")); // sipariş anındaki oran
        SalesOrder order = salesOrderService.create(COMPANY, 1L, draft);
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();

        // arkadan ürün KDV'si %20'ye çıkar
        Product reloaded = productRepository.findById(p.getId()).orElseThrow();
        reloaded.setSalesVatRate(new BigDecimal("20"));
        productRepository.saveAndFlush(reloaded);
        boundary();

        Invoice inv = salesOrderToInvoiceService.convert(COMPANY, 1L, order.getId(), null);
        assertThat(inv.getItems().get(0).getVatRate()).isEqualByComparingTo("10"); // sipariş oranı korundu
        // 4 × 100 = 400 net, %10 → 40 KDV
        assertThat(inv.getVatTotal()).isEqualByComparingTo("40.00");
    }

    // ═══════════════════════════ KİLİT · numaratör benzersizliği (087/106) ═══════════════════

    @Test
    void lock_numerator_producesDistinctOrderNumbers_andUniqueIndexRejectsDuplicate() {
        Customer c = customer("MUS-NUM-1");
        Product p = product("URN-NUM-1");
        Warehouse w = warehouse();

        java.util.Set<String> numbers = new java.util.HashSet<>();
        for (int i = 0; i < 6; i++) {
            numbers.add(salesOrderService.create(COMPANY, 1L, order(c, w, p, "1", "1")).getOrderNumber());
            boundary();
        }
        assertThat(numbers).hasSize(6); // hepsi benzersiz

        // ux_sales_orders_number (company_id, order_number) - elle çift ekleme reddedilir
        String dup = numbers.iterator().next();
        assertThatThrownBy(() -> {
            entityManager.createNativeQuery(
                            "INSERT INTO sales_orders (company_id, order_number, order_date, status) "
                                    + "VALUES (:cid, :num, CURRENT_DATE, 'DRAFT')")
                    .setParameter("cid", COMPANY)
                    .setParameter("num", dup)
                    .executeUpdate();
            entityManager.flush();
        }).isInstanceOf(Exception.class);
    }

    // ─────────────────────────────────────────── helpers ───────────────────────────────────

    private SalesOrder order(Customer c, Warehouse w, Product p, String qty, String price) {
        SalesOrder o = new SalesOrder();
        o.setCustomerId(c.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        SalesOrderItem it = new SalesOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal(price));
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        return o;
    }

    private Customer customer(String code) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode(code + "-" + System.nanoTime());
        c.setCompanyName("Test " + code);
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private Product product(String code) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode(code + "-" + System.nanoTime());
        p.setProductName("Test " + code);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setPurchasePrice(new BigDecimal("60"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Test Depo " + System.nanoTime());
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        return warehouseRepository.saveAndFlush(w);
    }

    private Product fresh(Long id) {
        boundary();
        return productRepository.findById(id).orElseThrow();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
