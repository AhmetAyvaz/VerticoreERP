package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 189 - canlı bulgu (bug-hunting fork'u, 19. tur): madde 188'in TRANSFER
 * iptalinde düzelttiği AYNI hata sınıfı - lot takipli üründe onaylı bir Satın Alma Faturası iptal
 * edilince `stock_lots` hiç güncellenmiyordu ({@code confirmEfatura()} mal kabulde {@code
 * stockLotService.receive()} ile parti kaydediyordu, {@code cancelApproved()} bunun simetriğini
 * hiç çağırmıyordu - company-wide toplam doğru düşse de hayalet bir parti kalıcı kalıyordu).
 */
@SpringBootTest
@Transactional
class Madde189PurchaseInvoiceCancelLotTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired StockLotRepository stockLotRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void cancellingConfirmedPurchaseInvoice_withLotProduct_removesPhantomLot() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));

        Supplier supplier = persistSupplier();
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setSupplierId(supplier.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceNumber("M189-" + (seq++));
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setCurrency("TRY");
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setNetTotal(new BigDecimal("1000.00"));
        invoice.setVatTotal(new BigDecimal("200.00"));
        invoice.setGrandTotal(new BigDecimal("1200.00"));

        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("1200.00"));
        item.setLotNo("M189-LOT1");
        item.setPurchaseInvoice(invoice);
        invoice.getItems().add(item);
        Long invoiceId = purchaseInvoiceRepository.save(invoice).getId();

        purchaseInvoiceService.approve(invoiceId, 1L);
        purchaseInvoiceService.sendToGib(invoiceId, 1L);
        purchaseInvoiceService.confirmEfatura(invoiceId, 1L, null);

        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(product.getId(), "M189-LOT1")).isEqualByComparingTo("10");

        purchaseInvoiceService.cancelApproved(invoiceId, 1L);

        // BUG fixed: hem toplam stok hem lot defteri sıfıra dönmeli.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        assertThat(lotQty(product.getId(), "M189-LOT1")).isEqualByComparingTo("0");
    }

    private BigDecimal lotQty(Long productId, String lotNo) {
        return stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, productId).stream()
                .filter(l -> lotNo.equals(l.getLotNo()))
                .findFirst()
                .map(StockLot::getQtyOnHand)
                .orElse(BigDecimal.ZERO);
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M189-" + (seq++));
        product.setProductName("M189 Lot Urun");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType("LOT");
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M189 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Supplier persistSupplier() {
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode("M189-SUP-" + (seq++));
        supplier.setCompanyName("M189 Test Tedarikci");
        return supplierRepository.save(supplier);
    }
}
