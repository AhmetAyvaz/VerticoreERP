package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Acik irsaliye -&gt; fatura donusturme + onay uctan uca dogrulamasi (bkz.
 * SS15 madde 4a). Bu test, gecmiste bulunan iki gercek hatayi kilitler:
 * (1) donusturulen faturada net/vat/grand toplamlari ve payment_type hic
 * hesaplanmiyordu, (2) irsaliyeden gelen faturalarda stok dongusu
 * calismadigi icin invoice.items lazy-init hatasi veriyordu.
 */
@SpringBootTest
@Transactional
class DeliveryNoteToInvoiceIntegrationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired
    private DeliveryNoteService deliveryNoteService;

    @Autowired
    private DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;

    @Autowired
    private SalesInvoiceService salesInvoiceService;

    @Autowired
    private DeliveryNoteRepository deliveryNoteRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SupplierRepository supplierRepository;

    @Autowired
    private PurchaseInvoiceService purchaseInvoiceService;

    /**
     * bkz. PROGRESS madde 161 FAZ 1 ("Belge Çağır" satın alma paritesi) —
     * {@link DeliveryNoteToInvoiceService#convertToPurchaseInvoice(List, LocalDate, Map)} kısmi
     * (kalem-bazlı miktar) overload'ı: irsaliye TAMAMI değil yalnızca seçilen miktar faturalanır,
     * irsaliye OPEN kalmalı (kalan miktar sonraki bir faturada tekrar çekilebilir), ve fatura
     * ONAYLANDIĞINDA irsaliye kaleminin invoiced_quantity'si (yalnızca o miktar kadar) güncellenmeli.
     */
    @Test
    void convertToPurchaseInvoice_partialQuantity_leavesDeliveryNoteOpenAndTracksRemainingQuantity() {
        Supplier supplier = persistSupplier("TED-DN-1");
        Product product = persistProduct("URN-PDN-1");
        Warehouse warehouse = persistWarehouse();

        DeliveryNote deliveryNote = new DeliveryNote();
        deliveryNote.setCompanyId(COMPANY_ID);
        deliveryNote.setDirection(Direction.PURCHASE);
        deliveryNote.setDeliveryNoteNumber("GIRS-TEST-001");
        deliveryNote.setPartyType(PartyType.SUPPLIER);
        deliveryNote.setPartyId(supplier.getId());
        deliveryNote.setWarehouseId(warehouse.getId());
        deliveryNote.setDeliveryDate(LocalDate.now());
        deliveryNote.setSource(DocumentSource.STANDARD);

        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("40.00"));
        item.setDeliveryNote(deliveryNote);
        deliveryNote.getItems().add(item);

        DeliveryNote savedNote = deliveryNoteService.create(deliveryNote);
        Long dnItemId = savedNote.getItems().get(0).getId();

        // Yalnızca 4/10 birim faturalanır (kısmi).
        PurchaseInvoice invoice = deliveryNoteToInvoiceService.convertToPurchaseInvoice(
                List.of(savedNote.getId()), LocalDate.now(), Map.of(dnItemId, new BigDecimal("4")));
        assertThat(invoice.getNetTotal()).isEqualByComparingTo("160.00");

        DeliveryNote reloadedAfterConvert = deliveryNoteRepository.findById(savedNote.getId()).orElseThrow();
        assertThat(reloadedAfterConvert.getStatus()).isEqualTo(DeliveryNoteStatus.OPEN);
        assertThat(reloadedAfterConvert.getItems().get(0).getInvoicedQuantity()).isEqualByComparingTo("0");

        User approver = persistUser("dn.approver.purchase");
        purchaseInvoiceService.approve(invoice.getId(), approver.getId());

        DeliveryNote reloadedAfterApprove = deliveryNoteRepository.findById(savedNote.getId()).orElseThrow();
        assertThat(reloadedAfterApprove.getStatus()).isEqualTo(DeliveryNoteStatus.OPEN);
        assertThat(reloadedAfterApprove.getItems().get(0).getInvoicedQuantity()).isEqualByComparingTo("4");
        assertThat(reloadedAfterApprove.getItems().get(0).getRemainingInvoiceQuantity()).isEqualByComparingTo("6");

        // bkz. PROGRESS madde 161 FAZ 4 - kısmen (4/10) faturalanmış bu irsaliye artık status=OPEN
        // olsa bile TAMAMEN iptal edilemez (aksi halde zaten kesilmiş faturanın kaynak izi
        // geçersiz bir irsaliyeye işaret ederdi).
        assertThat(reloadedAfterApprove.getStatus()).isEqualTo(DeliveryNoteStatus.OPEN);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> deliveryNoteService.cancel(savedNote.getId()))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    /** bkz. PROGRESS madde 161 FAZ 4 - hiç faturalanmamış (invoiced_quantity=0) bir irsaliyenin
     * hâlâ normal şekilde iptal edilebildiğinin regresyon güvencesi (yukarıdaki testin tersi). */
    @Test
    void cancel_deliveryNoteWithNoInvoicedQuantity_stillSucceeds() {
        Supplier supplier = persistSupplier("TED-DN-2");
        Product product = persistProduct("URN-PDN-2");
        Warehouse warehouse = persistWarehouse();

        DeliveryNote deliveryNote = new DeliveryNote();
        deliveryNote.setCompanyId(COMPANY_ID);
        deliveryNote.setDirection(Direction.PURCHASE);
        deliveryNote.setDeliveryNoteNumber("GIRS-TEST-002");
        deliveryNote.setPartyType(PartyType.SUPPLIER);
        deliveryNote.setPartyId(supplier.getId());
        deliveryNote.setWarehouseId(warehouse.getId());
        deliveryNote.setDeliveryDate(LocalDate.now());
        deliveryNote.setSource(DocumentSource.STANDARD);

        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("40.00"));
        item.setDeliveryNote(deliveryNote);
        deliveryNote.getItems().add(item);

        DeliveryNote savedNote = deliveryNoteService.create(deliveryNote);
        DeliveryNote cancelled = deliveryNoteService.cancel(savedNote.getId());
        assertThat(cancelled.getStatus()).isEqualTo(DeliveryNoteStatus.CANCELLED);
    }

    @Test
    void convertedInvoiceHasTotalsAndApprovesWithoutDuplicatingStockMovement() {
        User approver = persistUser("dn.approver");
        Customer customer = persistCustomer("MUS-DN-1");
        Product product = persistProduct("URN-DN-1");
        Warehouse warehouse = persistWarehouse();

        DeliveryNote deliveryNote = new DeliveryNote();
        deliveryNote.setCompanyId(COMPANY_ID);
        deliveryNote.setDirection(Direction.SALES);
        deliveryNote.setDeliveryNoteNumber("IRS-TEST-001");
        deliveryNote.setPartyType(PartyType.CUSTOMER);
        deliveryNote.setPartyId(customer.getId());
        deliveryNote.setWarehouseId(warehouse.getId());
        deliveryNote.setDeliveryDate(LocalDate.now());
        deliveryNote.setSource(DocumentSource.STANDARD);

        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("3"));
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setDeliveryNote(deliveryNote);
        deliveryNote.getItems().add(item);

        DeliveryNote savedNote = deliveryNoteService.create(deliveryNote);
        assertThat(savedNote.getStatus()).isEqualTo(DeliveryNoteStatus.OPEN);

        long stockMovementsBeforeConversion = stockMovementRepository.count();

        Invoice invoice = deliveryNoteToInvoiceService.convertToSalesInvoice(List.of(savedNote.getId()), LocalDate.now());

        // Bug 1 regresyonu: toplamlar ve odeme tipi bos kalmamali.
        assertThat(invoice.getPaymentType()).isEqualTo(PaymentType.CREDIT);
        assertThat(invoice.getNetTotal()).isEqualByComparingTo("150.00");
        assertThat(invoice.getVatTotal()).isEqualByComparingTo("30.00");
        assertThat(invoice.getGrandTotal()).isEqualByComparingTo("180.00");

        DeliveryNote reloadedNote = deliveryNoteRepository.findById(savedNote.getId()).orElseThrow();
        assertThat(reloadedNote.getStatus()).isEqualTo(DeliveryNoteStatus.INVOICED);

        // Bug 2 regresyonu: onay sirasinda lazy-init hatasi firlatilmamali ve
        // irsaliyeden gelen fatura icin stok hareketi tekrar olusturulmamali.
        Invoice approved = salesInvoiceService.approve(invoice.getId(), approver.getId());
        assertThat(approved.getStatus()).isEqualTo(DocumentStatus.APPROVED);
        assertThat(approved.getItems()).hasSize(1);

        assertThat(stockMovementRepository.count()).isEqualTo(stockMovementsBeforeConversion);
    }

    private User persistUser(String username) {
        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername(username);
        user.setFullName("Test User");
        user.setRole(UserRole.MUHASEBECI);
        return userRepository.save(user);
    }

    private Supplier persistSupplier(String code) {
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY_ID);
        supplier.setSupplierCode(code);
        supplier.setCompanyName("Test Tedarikçi " + code);
        return supplierRepository.save(supplier);
    }

    private Customer persistCustomer(String code) {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY_ID);
        customer.setCustomerCode(code);
        customer.setCompanyName("Test Müşteri " + code);
        return customerRepository.save(customer);
    }

    private Product persistProduct(String code) {
        Product product = new Product();
        product.setSalesVatRate(new java.math.BigDecimal("20"));
        product.setPurchaseVatRate(new java.math.BigDecimal("20"));
        product.setCompanyId(COMPANY_ID);
        product.setStockCode(code);
        product.setProductName("Test Urun " + code);
        product.setUnit("ADET");
        product.setCurrentStock(new BigDecimal("100"));
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY_ID);
        warehouse.setWarehouseName("Test Depo");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
