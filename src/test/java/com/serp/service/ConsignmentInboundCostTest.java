package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * test.md STK-08 - konsinye GİRİŞ (mülkiyeti tedarikçide olan emanet mal) eskiden hareketli ortalama maliyetimize
 * giriyordu (100 TL ortalamalı üründe 80 TL'lik emanet giriş ortalamayı 95,79'a düşürdü). Artık yalnız miktar girer;
 * maliyete giriş mülkiyet devrinde (Konsinye Al) fatura maliyetiyle olur.
 */
@SpringBootTest
@Transactional
class ConsignmentInboundCostTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;
    private Product product;
    private Warehouse warehouse;
    private Supplier supplier;

    @BeforeEach
    void setUp() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("STK08-" + (seq++));
        product.setProductName("STK08 Urun");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setMovingAvgCost(BigDecimal.ZERO);
        product = productRepository.save(product);
        warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("STK08 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);
        supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode("STK08-SUP-" + (seq++));
        supplier.setCompanyName("STK08 Tedarikci");
        supplier = supplierRepository.save(supplier);
        // kendi malımız: 10 adet × 100
        voucher(StockVoucherType.OPENING, "IN", null, null, "10", "100");
    }

    @Test
    void consignmentInbound_addsQuantityButDoesNotChangeOurAverageCost() {
        StockVoucher in = voucher(StockVoucherType.CONSIGNMENT, "IN", "SUPPLIER", supplier.getId(), "4", "80");

        Product p = productRepository.findById(product.getId()).orElseThrow();
        assertThat(p.getCurrentStock()).isEqualByComparingTo("14");
        assertThat(p.getMovingAvgCost()).isEqualByComparingTo("100"); // eskiden 94,2857 (10×100 + 4×80) / 14

        stockVoucherService.cancel(COMPANY, in.getId(), 1L);
        p = productRepository.findById(product.getId()).orElseThrow();
        assertThat(p.getCurrentStock()).isEqualByComparingTo("10");
        assertThat(p.getMovingAvgCost()).isEqualByComparingTo("100");
    }

    @Test
    void konsinyeAl_capitalizesTheInvoiceCostAtOwnershipTransfer() {
        voucher(StockVoucherType.CONSIGNMENT, "IN", "SUPPLIER", supplier.getId(), "4", "80");

        PurchaseInvoice invoice = purchaseInvoiceRepository.save(settlement("4", "90"));
        purchaseInvoiceService.approve(invoice.getId(), 1L);
        purchaseInvoiceService.sendToGib(invoice.getId(), 1L);
        purchaseInvoiceService.confirmEfatura(invoice.getId(), 1L, null);

        Product p = productRepository.findById(product.getId()).orElseThrow();
        assertThat(p.getCurrentStock()).isEqualByComparingTo("14"); // miktar tekrar artmaz
        // (10 × 100 + 4 × 90) / 14 = 97,1429 - emanet 80 TL değil, fatura maliyeti 90 TL
        assertThat(p.getMovingAvgCost()).isEqualByComparingTo("97.1429");
    }

    private StockVoucher voucher(StockVoucherType type, String direction, String partyType, Long partyId, String qty, String cost) {
        StockVoucher v = new StockVoucher();
        v.setVoucherType(type);
        v.setDirection(direction);
        v.setWarehouseId(warehouse.getId());
        v.setPartyType(partyType);
        v.setPartyId(partyId);
        v.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitCost(new BigDecimal(cost));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, v, List.of(item));
        return stockVoucherService.approve(COMPANY, saved.getId(), 1L);
    }

    private PurchaseInvoice settlement(String qty, String price) {
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setSupplierId(supplier.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceNumber("STK08-A-" + (seq++));
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setCurrency("TRY");
        invoice.setStatus(DocumentStatus.DRAFT);
        BigDecimal net = new BigDecimal(qty).multiply(new BigDecimal(price));
        BigDecimal vat = net.multiply(new BigDecimal("0.20"));
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));
        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitPrice(new BigDecimal(price));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.add(vat));
        item.setIsConsignmentSettlement(true);
        item.setPurchaseInvoice(invoice);
        invoice.getItems().add(item);
        return invoice;
    }
}
