package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.accounting.AccountRole;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * test.md STK-05 - konsinye fişindeki maliyet eskiden hiçbir yevmiyeye gitmiyordu ("süs"). Artık Muhasebe Hesap
 * Tanımları'ndaki konsinye rollerine nazım kayıt atılır; Konsinye Sat/Al faturası kapatılan miktar oranında kaydı
 * kapatır, fiş/fatura iptali ters kayıt atar; rol tanımsızsa fiş onaylanamaz.
 */
@SpringBootTest
@Transactional
class ConsignmentMemoAccountTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired AccountRoleService accountRoleService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired ConsignmentBalanceRepository consignmentBalanceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void outboundConsignment_postsMemoEntry_settlementClosesProportionally_andCancelReopens() {
        String goods = accountRoleService.require(COMPANY, AccountRole.CONSIGNMENT_OUT_GOODS);
        String contra = accountRoleService.require(COMPANY, AccountRole.CONSIGNMENT_OUT_CONTRA);
        Product p = persistProduct(new BigDecimal("20"), new BigDecimal("30"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        StockVoucher v = consignment("OUT", "CUSTOMER", c.getId(), w, p, new BigDecimal("8"), null);
        assertThat(v.getJournalEntryId()).isNotNull();
        assertLines(v.getJournalEntryId(), goods, contra, "240.00"); // 8 × 30
        assertThat(balance("OUT", "CUSTOMER", c.getId(), p.getId()).getMemoValue()).isEqualByComparingTo("240.00");

        Invoice invoice = invoiceRepository.save(salesSettlement(c, w, p, new BigDecimal("5")));
        salesInvoiceService.approve(invoice.getId(), 1L);

        JournalEntry settled = entry(PostingEventType.SALES_INVOICE_CONSIGNMENT_SETTLED, invoice.getId());
        assertLines(settled.getId(), contra, goods, "150.00"); // 240 × 5/8
        assertThat(balance("OUT", "CUSTOMER", c.getId(), p.getId()).getMemoValue()).isEqualByComparingTo("90.00");
        assertThat(invoiceRepository.findById(invoice.getId()).orElseThrow().getItems().get(0).getConsignmentMemoValue())
                .isEqualByComparingTo("150.00");

        salesInvoiceService.cancelBeforeGibSend(invoice.getId(), 1L);
        JournalEntry reopened = entry(PostingEventType.SALES_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED, invoice.getId());
        assertLines(reopened.getId(), goods, contra, "150.00");
        assertThat(balance("OUT", "CUSTOMER", c.getId(), p.getId()).getMemoValue()).isEqualByComparingTo("240.00");
    }

    @Test
    void cancellingConsignmentVoucher_reversesMemoEntry() {
        String goods = accountRoleService.require(COMPANY, AccountRole.CONSIGNMENT_OUT_GOODS);
        String contra = accountRoleService.require(COMPANY, AccountRole.CONSIGNMENT_OUT_CONTRA);
        Product p = persistProduct(new BigDecimal("20"), new BigDecimal("30"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        StockVoucher v = consignment("OUT", "CUSTOMER", c.getId(), w, p, new BigDecimal("4"), null);
        StockVoucher cancelled = stockVoucherService.cancel(COMPANY, v.getId(), 1L);

        assertThat(cancelled.getReversalJournalEntryId()).isNotNull();
        assertLines(cancelled.getReversalJournalEntryId(), contra, goods, "120.00");
        assertThat(balance("OUT", "CUSTOMER", c.getId(), p.getId()).getMemoValue()).isEqualByComparingTo("0");
    }

    @Test
    void undefinedConsignmentRole_blocksVoucherApproval() {
        accountRoleService.clear(COMPANY, AccountRole.CONSIGNMENT_OUT_CONTRA.name());
        Product p = persistProduct(new BigDecimal("20"), new BigDecimal("30"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        assertThatThrownBy(() -> consignment("OUT", "CUSTOMER", c.getId(), w, p, new BigDecimal("2"), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Konsinye Verilen Mallar Alacaklısı")
                .hasMessageContaining("tanımlı değil");
    }

    @Test
    void inboundConsignment_usesEntrustedGoodsRoles_andPurchaseSettlementClosesThem() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        String goods = accountRoleService.require(COMPANY, AccountRole.CONSIGNMENT_IN_GOODS);
        String contra = accountRoleService.require(COMPANY, AccountRole.CONSIGNMENT_IN_CONTRA);
        Product p = persistProduct(BigDecimal.ZERO, null);
        Warehouse w = persistWarehouse();
        Supplier s = persistSupplier();

        StockVoucher v = consignment("IN", "SUPPLIER", s.getId(), w, p, new BigDecimal("10"), new BigDecimal("25"));
        assertLines(v.getJournalEntryId(), goods, contra, "250.00");

        PurchaseInvoice invoice = purchaseInvoiceRepository.save(purchaseSettlement(s, w, p, new BigDecimal("6")));
        purchaseInvoiceService.approve(invoice.getId(), 1L);
        purchaseInvoiceService.sendToGib(invoice.getId(), 1L);
        purchaseInvoiceService.confirmEfatura(invoice.getId(), 1L, null);

        assertLines(entry(PostingEventType.PURCHASE_INVOICE_CONSIGNMENT_SETTLED, invoice.getId()).getId(), contra, goods, "150.00");
        assertThat(balance("IN", "SUPPLIER", s.getId(), p.getId()).getMemoValue()).isEqualByComparingTo("100.00");

        purchaseInvoiceService.cancelApproved(invoice.getId(), 1L);
        assertLines(entry(PostingEventType.PURCHASE_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED, invoice.getId()).getId(),
                goods, contra, "150.00");
        assertThat(balance("IN", "SUPPLIER", s.getId(), p.getId()).getMemoValue()).isEqualByComparingTo("250.00");
    }

    private void assertLines(Long entryId, String debitAccount, String creditAccount, String amount) {
        JournalEntry je = journalEntryRepository.findById(entryId).orElseThrow();
        List<JournalEntryLine> lines = je.getLines();
        assertThat(lines).hasSize(2);
        JournalEntryLine debit = lines.stream().filter(l -> l.getDebit() != null && l.getDebit().signum() > 0).findFirst().orElseThrow();
        JournalEntryLine credit = lines.stream().filter(l -> l.getCredit() != null && l.getCredit().signum() > 0).findFirst().orElseThrow();
        assertThat(debit.getAccountCode()).isEqualTo(debitAccount);
        assertThat(debit.getDebit()).isEqualByComparingTo(amount);
        assertThat(credit.getAccountCode()).isEqualTo(creditAccount);
        assertThat(credit.getCredit()).isEqualByComparingTo(amount);
    }

    private JournalEntry entry(PostingEventType event, Long sourceId) {
        return journalEntryRepository.findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(COMPANY, event, sourceId)
                .orElseThrow(() -> new AssertionError("Yevmiye yok: " + event + " #" + sourceId));
    }

    private ConsignmentBalance balance(String direction, String partyType, Long partyId, Long productId) {
        return consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(COMPANY, direction, partyType, partyId, productId)
                .orElseThrow();
    }

    private StockVoucher consignment(String direction, String partyType, Long partyId, Warehouse w, Product p,
            BigDecimal qty, BigDecimal unitCost) {
        StockVoucher v = new StockVoucher();
        v.setVoucherType(StockVoucherType.CONSIGNMENT);
        v.setDirection(direction);
        v.setWarehouseId(w.getId());
        v.setPartyType(partyType);
        v.setPartyId(partyId);
        v.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        item.setUnitCost(unitCost);
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, v, List.of(item));
        return stockVoucherService.approve(COMPANY, saved.getId(), 1L);
    }

    private Invoice salesSettlement(Customer c, Warehouse w, Product p, BigDecimal qty) {
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("STK05-" + (seq++));
        invoice.setCustomerId(c.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        BigDecimal net = qty.multiply(new BigDecimal("50"));
        BigDecimal vat = net.multiply(new BigDecimal("0.20"));
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));
        InvoiceItem item = new InvoiceItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.add(vat));
        item.setIsConsignmentSettlement(true);
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        return invoice;
    }

    private PurchaseInvoice purchaseSettlement(Supplier s, Warehouse w, Product p, BigDecimal qty) {
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setSupplierId(s.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceNumber("STK05-A-" + (seq++));
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setCurrency("TRY");
        invoice.setStatus(DocumentStatus.DRAFT);
        BigDecimal net = qty.multiply(new BigDecimal("40"));
        BigDecimal vat = net.multiply(new BigDecimal("0.20"));
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));
        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("40.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.add(vat));
        item.setIsConsignmentSettlement(true);
        item.setPurchaseInvoice(invoice);
        invoice.getItems().add(item);
        return invoice;
    }

    private Product persistProduct(BigDecimal stock, BigDecimal cost) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("STK05-" + (seq++));
        product.setProductName("STK05 Konsinye Urun");
        product.setUnit("ADET");
        product.setCurrentStock(stock);
        product.setPurchasePrice(cost);
        product.setMovingAvgCost(cost == null ? BigDecimal.ZERO : cost);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("STK05 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("STK05-CUS-" + (seq++));
        customer.setCompanyName("STK05 Musteri");
        return customerRepository.save(customer);
    }

    private Supplier persistSupplier() {
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode("STK05-SUP-" + (seq++));
        supplier.setCompanyName("STK05 Tedarikci");
        return supplierRepository.save(supplier);
    }
}
