package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.web.dto.OrderConversionRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. sohbet geçmişi (PROGRESS madde 164 devamı) - {@code SalesInvoiceService#rejectEfatura}
 * için bulunanla BİREBİR AYNI canlı bulgunun Satın Alma karşılığı: {@code PurchaseInvoiceService
 * #rejectEfatura}/{@code #cancelBeforeGibSend}, {@link #cancelApproved}'in AKSİNE {@code
 * orderFulfillmentService.onPurchaseInvoiceReversed}'i HİÇ çağırmıyordu - {@code #approve()}'da
 * (stok/cari CONFIRM'e ertelense de Sipariş etkisi ONAYDA işlenir, bkz. #approve() yorumu) zaten
 * artırılmış received/invoiced_quantity reddedilince/iptalde geri alınmıyordu.
 */
@SpringBootTest
@Transactional
class PurchaseInvoiceRejectReleasesOrderTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseOrderToInvoiceService purchaseOrderToInvoiceService;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    private void mockIntegrator() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    @Test
    void commercialInvoiceRejectedByBuyer_releasesLinkedOrderForReuse() {
        mockIntegrator();
        Supplier supplier = persistSupplier("PIR-REJ");
        Product product = persistProduct("PIR-REJ");
        Warehouse warehouse = persistWarehouse();

        PurchaseOrder order = new PurchaseOrder();
        order.setCompanyId(COMPANY);
        order.setSupplierId(supplier.getId());
        order.setWarehouseId(warehouse.getId());
        order.setOrderDate(LocalDate.now());
        order.setCreatedAt(java.time.LocalDateTime.now());
        order.setUpdatedAt(java.time.LocalDateTime.now());
        order.setStatus(PurchaseOrderStatus.APPROVED);
        order.setOrderNumber("SAS-PIR-REJ-" + (seq++));
        order.setCurrency("TRY");
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("15"));
        item.setUnitPrice(new BigDecimal("20"));
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);
        PurchaseOrder saved = purchaseOrderRepository.save(order);
        Long itemId = saved.getItems().get(0).getId();

        OrderConversionRequest req = new OrderConversionRequest();
        req.setDocumentDate(LocalDate.now());
        OrderConversionRequest.Line line = new OrderConversionRequest.Line();
        line.setOrderItemId(itemId);
        line.setQuantity(new BigDecimal("15"));
        req.getLines().add(line);

        PurchaseInvoice invoice = purchaseOrderToInvoiceService.convert(COMPANY, 1L, saved.getId(), req);

        invoice.setInvoiceProfile("TICARIFATURA");
        purchaseInvoiceRepository.save(invoice);
        purchaseInvoiceService.rejectEfatura(invoice.getId(), 1L);

        PurchaseOrder after = purchaseOrderRepository.findById(saved.getId()).orElseThrow();
        assertThat(after.getItems().get(0).getInvoicedQuantity()).isEqualByComparingTo("0");
        assertThat(after.getItems().get(0).getReceivedQuantity()).isEqualByComparingTo("0");
        // "Belge Çağır" eligibility SourceDocumentService#openPurchaseOrders'da tam bu status'a bakar.
        assertThat(after.getStatus()).isEqualTo(PurchaseOrderStatus.APPROVED);
    }

@Test
    void basicInvoiceCannotBeRejected_andApproveAccountsWithoutGib() {
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("PIR-TEMEL-" + (seq++));
        Supplier supplier = persistSupplier("PIR-TEMEL");
        invoice.setSupplierId(supplier.getId());
        invoice.setWarehouseId(persistWarehouse().getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setInvoiceProfile("TEMELFATURA");
        invoice.setStatus(com.serp.domain.common.DocumentStatus.DRAFT);
        invoice.setEfaturaStatus(com.serp.domain.common.EfaturaStatus.NONE);
        invoice.setCurrency("TRY");
        invoice.setNetTotal(new BigDecimal("100"));
        invoice.setVatTotal(new BigDecimal("20"));
        invoice.setGrandTotal(new BigDecimal("120"));
        PurchaseInvoiceItem it = new PurchaseInvoiceItem();
        it.setProductId(persistProduct("PIR-TEMEL").getId());
        it.setQuantity(new BigDecimal("5"));
        it.setUnitPrice(new BigDecimal("20"));
        it.setVatRate(new BigDecimal("20"));
        it.setPurchaseInvoice(invoice);
        invoice.getItems().add(it);
        Long id = purchaseInvoiceRepository.save(invoice).getId();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> purchaseInvoiceService.rejectEfatura(id, 1L))
                .hasMessageContaining("Temel");

        PurchaseInvoice approved = purchaseInvoiceService.approve(id, 1L);
        assertThat(approved.getEfaturaStatus()).isEqualTo(com.serp.domain.common.EfaturaStatus.CONFIRMED);
        assertThat(supplierRepository.findById(supplier.getId()).orElseThrow().getBalance()).isEqualByComparingTo("120");
    }

    @Test
    void deliveryNoteAfterDirectInvoiceForSameOrderItem_isBlockedToAvoidDoubleStockEntry() {
        Supplier supplier = persistSupplier("PIR-DBL");
        Product product = persistProduct("PIR-DBL");
        Warehouse warehouse = persistWarehouse();

        PurchaseOrder order = new PurchaseOrder();
        order.setCompanyId(COMPANY);
        order.setSupplierId(supplier.getId());
        order.setWarehouseId(warehouse.getId());
        order.setOrderDate(LocalDate.now());
        order.setCreatedAt(java.time.LocalDateTime.now());
        order.setUpdatedAt(java.time.LocalDateTime.now());
        order.setStatus(PurchaseOrderStatus.APPROVED);
        order.setOrderNumber("SAS-PIR-DBL-" + (seq++));
        order.setCurrency("TRY");
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("15"));
        item.setUnitPrice(new BigDecimal("20"));
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);
        PurchaseOrder saved = purchaseOrderRepository.save(order);
        Long itemId = saved.getItems().get(0).getId();

        OrderConversionRequest req = new OrderConversionRequest();
        req.setDocumentDate(LocalDate.now());
        OrderConversionRequest.Line line = new OrderConversionRequest.Line();
        line.setOrderItemId(itemId);
        line.setQuantity(new BigDecimal("15"));
        req.getLines().add(line);
        PurchaseInvoice invoice = purchaseOrderToInvoiceService.convert(COMPANY, 1L, saved.getId(), req);
        purchaseInvoiceService.approve(invoice.getId(), 1L);

        com.serp.domain.deliverynote.DeliveryNote dn = new com.serp.domain.deliverynote.DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(com.serp.domain.common.Direction.PURCHASE);
        dn.setDeliveryNoteNumber("PIR-DBL-DN-" + (seq++));
        dn.setPartyType(com.serp.domain.common.PartyType.SUPPLIER);
        dn.setPartyId(supplier.getId());
        dn.setWarehouseId(warehouse.getId());
        dn.setDeliveryDate(LocalDate.now());
        com.serp.domain.deliverynote.DeliveryNoteItem dnItem = new com.serp.domain.deliverynote.DeliveryNoteItem();
        dnItem.setProductId(product.getId());
        dnItem.setQuantity(new BigDecimal("15"));
        dnItem.setUnitPrice(new BigDecimal("20"));
        dnItem.setSourceOrderItemId(itemId);
        dnItem.setDeliveryNote(dn);
        dn.getItems().add(dnItem);
        com.serp.domain.deliverynote.DeliveryNote savedDn = deliveryNoteService.create(dn);
        deliveryNoteService.submitForApproval(savedDn.getId());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> deliveryNoteService.approve(savedDn.getId()))
                .hasMessageContaining("ikinci kez");
    }

    private Supplier persistSupplier(String code) {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode(code + "-" + (seq++));
        s.setCompanyName("Test Tedarikçi " + code);
        return supplierRepository.save(s);
    }

    private Product persistProduct(String code) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode(code + "-" + (seq++));
        p.setProductName("Test Urun " + code);
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("100"));
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Test Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
