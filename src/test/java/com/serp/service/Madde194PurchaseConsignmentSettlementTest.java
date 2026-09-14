package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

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
import com.serp.repository.ConsignmentBalanceRepository;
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
 * bkz. PROGRESS madde 194 - canlı bulgu (bug-hunting fork'u, 23. tur): madde 173'ün SALES/OUT
 * (Konsinye Sat) için kurduğu mimarinin PURCHASE/IN (Konsinye Al - tedarikçi konsinyesi)
 * simetriği hiç yoktu. Tedarikçide CONSIGNMENT/IN Stok Fişi ile fiilen depoya alınmış mal
 * faturalandırılmak istendiğinde eskiden TEK yol normal bir Satın Alma Faturası kesmekti - bu hem
 * gerçek stoğu İKİNCİ KEZ artırıyordu (hayalet fazla stok) hem de {@code ConsignmentBalance}'ı
 * hiç kapatmıyordu (kalıcı olarak yanlış/sıkışık kalıyordu).
 */
@SpringBootTest
@Transactional
class Madde194PurchaseConsignmentSettlementTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired ConsignmentBalanceRepository consignmentBalanceRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void settlingSupplierConsignment_doesNotDoubleIncrementStock_andClosesConsignmentBalance() {
        mockIntegratorSuccess();
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        Supplier s = persistSupplier();

        receiveToConsignment(p, w, s, new BigDecimal("10"));
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10"); // 0 + 10 (fiilen depoya girdi)
        assertThat(openConsignmentQty(s.getId(), p.getId())).isEqualByComparingTo("10");

        Long invoiceId = createAndConfirmSettlement(s, w, p, new BigDecimal("6"));

        // BUG fixed: eskiden burada 16 (10 + 6, ikinci kez artırılmış - hayalet fazla stok)
        // çıkardı - doğrusu 10 (mal zaten CONSIGNMENT/IN mal kabulünde depoya girmişti).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(openConsignmentQty(s.getId(), p.getId())).isEqualByComparingTo("4"); // 10 - 6

        PurchaseInvoice confirmed = purchaseInvoiceRepository.findById(invoiceId).orElseThrow();
        assertThat(confirmed.getStatus()).isEqualTo(DocumentStatus.APPROVED);
    }

    @Test
    void settlingMoreThanOpenSupplierConsignmentBalance_isRejected() {
        mockIntegratorSuccess();
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        Supplier s = persistSupplier();

        receiveToConsignment(p, w, s, new BigDecimal("3"));

        PurchaseInvoice invoice = settlementInvoice(s, w, p, new BigDecimal("9"));
        Long invoiceId = purchaseInvoiceRepository.save(invoice).getId();
        purchaseInvoiceService.approve(invoiceId, 1L);
        purchaseInvoiceService.sendToGib(invoiceId, 1L);

        assertThatThrownBy(() -> purchaseInvoiceService.confirmEfatura(invoiceId, 1L, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("konsinye bakiyesi yok");
    }

    @Test
    void cancellingSettlementInvoice_returnsQuantityToConsignmentBalance_notFromWarehouseStock() {
        mockIntegratorSuccess();
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        Supplier s = persistSupplier();

        receiveToConsignment(p, w, s, new BigDecimal("5"));

        Long invoiceId = createAndConfirmSettlement(s, w, p, new BigDecimal("5"));
        assertThat(openConsignmentQty(s.getId(), p.getId())).isEqualByComparingTo("0");
        BigDecimal stockAfterConfirm = productRepository.findById(p.getId()).orElseThrow().getCurrentStock();

        purchaseInvoiceService.cancelApproved(invoiceId, 1L);

        // Depo stoğu HİÇ değişmemeli (iptalde de depodan "geri düşülmez" - hiç oraya tekrar girmemişti).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(stockAfterConfirm);
        // Konsinye bakiyesi geri gelmeli.
        assertThat(openConsignmentQty(s.getId(), p.getId())).isEqualByComparingTo("5");
    }

    private void mockIntegratorSuccess() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    private Long createAndConfirmSettlement(Supplier s, Warehouse w, Product p, BigDecimal qty) {
        PurchaseInvoice invoice = settlementInvoice(s, w, p, qty);
        Long invoiceId = purchaseInvoiceRepository.save(invoice).getId();
        purchaseInvoiceService.approve(invoiceId, 1L);
        purchaseInvoiceService.sendToGib(invoiceId, 1L);
        purchaseInvoiceService.confirmEfatura(invoiceId, 1L, null);
        return invoiceId;
    }

    private BigDecimal openConsignmentQty(Long supplierId, Long productId) {
        return consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(COMPANY, "IN", "SUPPLIER", supplierId, productId)
                .map(ConsignmentBalance::getQtyOnHand)
                .orElse(BigDecimal.ZERO);
    }

    private void receiveToConsignment(Product p, Warehouse w, Supplier s, BigDecimal qty) {
        StockVoucher v = new StockVoucher();
        v.setVoucherType(StockVoucherType.CONSIGNMENT);
        v.setDirection("IN");
        v.setWarehouseId(w.getId());
        v.setPartyType("SUPPLIER");
        v.setPartyId(s.getId());
        v.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, v, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);
    }

    private PurchaseInvoice settlementInvoice(Supplier s, Warehouse w, Product p, BigDecimal qty) {
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setSupplierId(s.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceNumber("M194-KONS-" + (seq++));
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

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M194-" + (seq++));
        product.setProductName("M194 Test Urun");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M194 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Supplier persistSupplier() {
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode("M194-SUP-" + (seq++));
        supplier.setCompanyName("M194 Test Tedarikci");
        return supplierRepository.save(supplier);
    }
}
