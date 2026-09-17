package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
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
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 171 - canlı bulgu (bug-hunting fork'u): yabancı para birimli bir Satın Alma
 * Faturası onaylandığında, {@code PurchaseInvoiceService.confirmEfatura()} kalemin {@code
 * unitPrice}'ını (faturanın KENDİ para biriminde, bkz. {@code PurchaseInvoiceItem} sınıf yorumu)
 * TRY'ye çevirmeden doğrudan {@code stockMovementService.recordIn}'e veriyordu - {@code
 * product.movingAvgCost} kalıcı olarak döviz tutarı kadar (TRY karşılığı yerine) küçük bir değere
 * sabitleniyordu. Canlı kanıt: USD, $10/adet, gerçek kur ~48.52 iken movingAvgCost=10.0 çıkıyordu.
 */
@SpringBootTest
@Transactional
class PurchaseInvoiceForeignCurrencyCostTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired ExchangeRateService exchangeRateService;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void usdPurchaseInvoice_confirmEfatura_convertsLineCostToTry() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));

        Supplier supplier = persistSupplier();
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();

        LocalDate invoiceDate = LocalDate.now();
        BigDecimal rate = exchangeRateService.sellingRateInTry(COMPANY, "USD", invoiceDate);

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setSupplierId(supplier.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceNumber("FC-USD-" + (seq++));
        invoice.setInvoiceDate(invoiceDate);
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setCurrency("USD");
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setNetTotal(new BigDecimal("100.00"));
        invoice.setVatTotal(new BigDecimal("20.00"));
        invoice.setGrandTotal(new BigDecimal("120.00"));

        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("10.00")); // $10/adet
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("120.00"));
        item.setPurchaseInvoice(invoice);
        invoice.getItems().add(item);
        Long invoiceId = purchaseInvoiceRepository.save(invoice).getId();

        purchaseInvoiceService.approve(invoiceId, 1L);
        purchaseInvoiceService.sendToGib(invoiceId, 1L);
        purchaseInvoiceService.confirmEfatura(invoiceId, 1L, null);

        BigDecimal expectedTryCost = new BigDecimal("10.00").multiply(rate).setScale(4, RoundingMode.HALF_UP);
        Product updated = productRepository.findById(product.getId()).orElseThrow();
        // BUG fixed: eskiden burada 10.0 (ham USD tutarı) çıkardı.
        assertThat(updated.getMovingAvgCost()).isEqualByComparingTo(expectedTryCost);
        assertThat(updated.getCurrentStock()).isEqualByComparingTo("10");
    }

    private Supplier persistSupplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("FC-SUP-" + (seq++));
        s.setCompanyName("FX Test Tedarikci");
        return supplierRepository.save(s);
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("FC-PROD-" + (seq++));
        p.setProductName("FX Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("FX Test Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
