package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 206 - canlı bulgu (bug-hunting fork'u, 35. tur): madde 203/204/205'in
 * kapattığı "dövizli kaynak belge → para birimi karışıyor" bug sınıfının dördüncü örneği -
 * {@code SalesOrderToInvoiceService}/{@code PurchaseOrderToInvoiceService}'in {@code
 * convertMany} (çoklu sipariş → TEK fatura birleştirme) metodları farklı para birimindeki
 * siparişleri TEK bir faturada birleştirebiliyordu; fatura yalnızca İLK siparişin currency'sini
 * alıyor, ama HER siparişin KENDİ ham (dönüştürülmemiş) unitPrice'ı satıra kopyalanıyordu - "USD"
 * etiketli bir faturada TRY tutarları (veya tam tersi) karışıyordu. Cari/depo tutarlılık
 * kontrolüyle AYNI gerekçe/desenle bir para birimi tutarlılık kontrolü eklendi.
 */
@SpringBootTest
@Transactional
class Madde206MultiCurrencyOrderMergeGuardTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired SalesOrderToInvoiceService salesOrderToInvoiceService;
    @Autowired PurchaseOrderService purchaseOrderService;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired PurchaseOrderToInvoiceService purchaseOrderToInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void salesOrders_differentCurrencies_cannotBeMergedIntoOneInvoice() {
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();
        Customer customer = persistCustomer();

        SalesOrder usdOrder = approvedSalesOrder(product, warehouse, customer, "USD", new BigDecimal("10"));
        SalesOrder tryOrder = approvedSalesOrder(product, warehouse, customer, "TRY", new BigDecimal("238"));

        // BUG fixed: eskiden burada hata FIRLATILMAZDI - iki farklı para biriminin ham tutarları
        // TEK ("ilk siparişin currency'si") etiketli bir faturada karışırdı.
        assertThatThrownBy(() -> salesOrderToInvoiceService.convertMany(
                COMPANY, 1L, List.of(usdOrder.getId(), tryOrder.getId()), LocalDate.now()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("para birimindeki siparişler");
    }

    @Test
    void salesOrders_sameCurrency_stillMergeCorrectly() {
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();
        Customer customer = persistCustomer();

        SalesOrder order1 = approvedSalesOrder(product, warehouse, customer, "USD", new BigDecimal("10"));
        SalesOrder order2 = approvedSalesOrder(product, warehouse, customer, "USD", new BigDecimal("20"));

        Invoice invoice = salesOrderToInvoiceService.convertMany(
                COMPANY, 1L, List.of(order1.getId(), order2.getId()), LocalDate.now());

        assertThat(invoice.getCurrency()).isEqualTo("USD");
        assertThat(invoice.getItems()).hasSize(2);
    }

    @Test
    void purchaseOrders_differentCurrencies_cannotBeMergedIntoOneInvoice() {
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();
        Supplier supplier = persistSupplier();

        PurchaseOrder usdOrder = approvedPurchaseOrder(product, warehouse, supplier, "USD", new BigDecimal("10"));
        PurchaseOrder tryOrder = approvedPurchaseOrder(product, warehouse, supplier, "TRY", new BigDecimal("238"));

        assertThatThrownBy(() -> purchaseOrderToInvoiceService.convertMany(
                COMPANY, 1L, List.of(usdOrder.getId(), tryOrder.getId()), LocalDate.now()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("para birimindeki siparişler");
    }

    private SalesOrder approvedSalesOrder(Product product, Warehouse w, Customer c, String currency, BigDecimal unitPrice) {
        SalesOrder order = new SalesOrder();
        order.setCustomerId(c.getId());
        order.setWarehouseId(w.getId());
        order.setOrderDate(LocalDate.now());
        order.setCurrency(currency);
        SalesOrderItem item = new SalesOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("2"));
        item.setUnitPrice(unitPrice);
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);

        SalesOrder created = salesOrderService.create(COMPANY, 1L, order);
        salesOrderService.submitForApproval(COMPANY, created.getId());
        return salesOrderService.approve(COMPANY, created.getId());
    }

    private PurchaseOrder approvedPurchaseOrder(Product product, Warehouse w, Supplier s, String currency, BigDecimal unitPrice) {
        PurchaseOrder order = new PurchaseOrder();
        order.setCompanyId(COMPANY);
        order.setSupplierId(s.getId());
        order.setWarehouseId(w.getId());
        order.setOrderDate(LocalDate.now());
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        order.setStatus(PurchaseOrderStatus.APPROVED);
        order.setOrderNumber("M206-PO-" + (seq++));
        order.setCurrency(currency);
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("2"));
        item.setUnitPrice(unitPrice);
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);
        return purchaseOrderRepository.save(order);
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M206-" + (seq++));
        p.setProductName("M206 Test Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("100"));
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M206 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M206-CUS-" + (seq++));
        c.setCompanyName("M206 Test Müşteri");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.save(c);
    }

    private Supplier persistSupplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M206-SUP-" + (seq++));
        s.setCompanyName("M206 Test Tedarikçi");
        return supplierRepository.save(s);
    }
}
