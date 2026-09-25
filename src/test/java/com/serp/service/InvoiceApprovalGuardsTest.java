package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/** UI/API denetimi regresyonu: sıfır tutar, geçersiz belge tarihi ve görev ayrılığı fatura onayında engellenir. */
@SpringBootTest
@Transactional
class InvoiceApprovalGuardsTest {

    private static final Long COMPANY = 1L;
    private static final Long CREATOR = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired StockMovementService stockMovementService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired com.serp.repository.UserRepository userRepository;
    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private Product product;
    private Warehouse warehouse;
    private Customer customer;
    private Long otherUser;

    @BeforeEach
    void setUp() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        long seq = System.nanoTime() % 100000;
        otherUser = userRepository.findAll().stream().map(u -> u.getId()).filter(i -> !CREATOR.equals(i)).findFirst().orElseThrow();
        product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("IAG-" + seq);
        product.setProductName("Kırmızı Mercimek");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType("NONE");
        product.setPurchasePrice(new BigDecimal("50"));
        product = productRepository.save(product);
        warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("Denetim Test Depo " + seq);
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);
        customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("IAG-" + seq);
        customer.setCompanyName("Ege Toptan Gıda Pazarlama Ltd. Şti.");
        customer.setBalance(BigDecimal.ZERO);
        customer = customerRepository.save(customer);
        stockMovementService.recordIn(COMPANY, product.getId(), warehouse.getId(), StockMovementType.ACILIS, null,
                new BigDecimal("100"), new BigDecimal("50"));
    }

    private Long draft(LocalDate date, String unitPrice) {
        BigDecimal net = new BigDecimal(unitPrice).multiply(new BigDecimal("2"));
        BigDecimal vat = net.multiply(new BigDecimal("0.20"));
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("IAG-FAT-" + System.nanoTime());
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(date);
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));
        invoice.setCreatedBy(CREATOR);
        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("2"));
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.add(vat));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        return invoiceRepository.save(invoice).getId();
    }

    @Test
    void zeroTotalInvoiceCannotBeApproved() {
        Long id = draft(LocalDate.now(), "0");
        assertThatThrownBy(() -> salesInvoiceService.approve(id, otherUser))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("sıfır");
    }

    @Test
    void futureDatedInvoiceCannotBeApproved() {
        Long id = draft(LocalDate.now().plusDays(3), "100");
        assertThatThrownBy(() -> salesInvoiceService.approve(id, otherUser))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("ileri");
    }

    @Test
    void normalInvoiceApprovesByAnotherUser() {
        Long id = draft(LocalDate.now(), "100");
        assertThat(salesInvoiceService.approve(id, otherUser).getStatus()).isNotNull();
    }

    @Test
    void creatorCannotApproveOwnInvoiceWhenSeparationOfDutiesIsOn() {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, "SALES_INV_APPROVER_MUST_DIFFER")
                .ifPresent(p -> p.setParamValue("true"));
        Long id = draft(LocalDate.now(), "100");
        assertThatThrownBy(() -> salesInvoiceService.approve(id, CREATOR))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Görev ayrılığı");
        assertThat(salesInvoiceService.approve(id, otherUser).getStatus()).isNotNull();
    }
}
