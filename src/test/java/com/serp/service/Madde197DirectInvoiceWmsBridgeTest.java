package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.wms.WmsOutboundService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 197 - canlı bulgu (bug-hunting fork'u, 26. tur): madde 196'nın İrsaliye
 * yolunda kapattığı "WMS staging açık depoda rezervasyon fiziksel sevkiyattan ÖNCE koşulsuz
 * çözülüyor" hatasının AYNISI, DOĞRUDAN (İrsaliyesiz) Satış Faturası yolunda da vardı -
 * {@code SalesInvoiceService.approve()}'un {@code orderFulfillmentService.onSalesInvoiceApproved}
 * çağrısı staging'den bağımsızdı VE {@code WmsStagingGateService.ensureOutboundDraftForInvoice}'ın
 * oluşturduğu WMS kalemleri {@code sourceOrderItemId} taşımadığından köprü GERÇEK sevkiyat anında
 * da hiç tetiklenemiyordu (iki ayrı, birbirini besleyen kırılma).
 */
@SpringBootTest
@Transactional
class Madde197DirectInvoiceWmsBridgeTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired SalesOrderToInvoiceService salesOrderToInvoiceService;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired WmsOutboundService wmsOutboundService;
    @Autowired WmsDocumentRelationRepository wmsDocumentRelationRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired EntityManager entityManager;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    private void boundary() {
        entityManager.flush();
        entityManager.clear();
    }

    private void mockIntegrator() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    @Test
    void directInvoiceApproval_onStagingWarehouse_doesNotTouchReservation_wmsDispatchDoes() {
        mockIntegrator();
        Customer c = customer();
        Product p = product();
        Warehouse w = warehouse();
        w.setHasOutboundStaging(true);
        w = warehouseRepository.saveAndFlush(w);

        SalesOrder order = salesOrderService.create(COMPANY, 1L, salesOrder(c, w, p, "8"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("8");

        Invoice invoice = salesOrderToInvoiceService.convert(COMPANY, 1L, order.getId(), null);
        boundary();
        salesInvoiceService.approve(invoice.getId(), 1L);
        boundary();

        // BUG fixed: doğrudan fatura onayı staging açık depoda rezervasyona/sipariş durumuna
        // HİÇ dokunmadı - fiziksel sevkiyat WMS'te henüz PENDING.
        assertThat(fresh(p.getId()).getCurrentStock()).isEqualByComparingTo("100");
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("8");
        assertThat(salesOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.APPROVED);

        // BUG fixed (ikinci kırılma): WMS taslağı artık sourceOrderItemId taşıyor - gerçek
        // sevkiyat anında sipariş köprüsüne ulaşılabiliyor.
        Long orderItemId = salesOrderRepository.findById(order.getId()).orElseThrow().getItems().get(0).getId();
        Long outboundHeaderId = wmsDocumentRelationRepository
                .findByRelatedDocumentTypeAndRelatedDocumentId(DocumentChainService.SALES_INVOICE, invoice.getId())
                .stream().findFirst().map(r -> r.getOutboundId()).orElseThrow();
        WmsOutboundHeader draft = wmsOutboundService.get(COMPANY, outboundHeaderId);
        assertThat(draft.getItems().get(0).getSourceOrderItemId()).isEqualTo(orderItemId);

        wmsOutboundService.dispatch(COMPANY, outboundHeaderId, null, "34TEST34");
        boundary();

        // BUG fixed: rezervasyon artık GERÇEK fiziksel sevkiyat anında çözülüyor.
        assertThat(fresh(p.getId()).getCurrentStock()).isEqualByComparingTo("92");
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("0");
        SalesOrder afterDispatch = salesOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterDispatch.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo("8");
        assertThat(afterDispatch.getItems().get(0).getInvoicedQuantity()).isEqualByComparingTo("8");
        assertThat(afterDispatch.getStatus()).isEqualTo(SalesOrderStatus.FULFILLED);

        wmsOutboundService.cancel(COMPANY, outboundHeaderId);
        boundary();

        // Simetrik geri alma.
        assertThat(fresh(p.getId()).getCurrentStock()).isEqualByComparingTo("100");
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("8");
        SalesOrder afterCancel = salesOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterCancel.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo("0");
        assertThat(afterCancel.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    private SalesOrder salesOrder(Customer c, Warehouse w, Product p, String qty) {
        SalesOrder o = new SalesOrder();
        o.setCustomerId(c.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        SalesOrderItem it = new SalesOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal("50"));
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        return o;
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M197-CUS-" + (seq++));
        c.setCompanyName("M197 Test Müşteri");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M197-" + (seq++));
        p.setProductName("M197 Test Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("50"));
        p.setPurchasePrice(new BigDecimal("30"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M197 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        return warehouseRepository.saveAndFlush(w);
    }

    private Product fresh(Long id) {
        boundary();
        return productRepository.findById(id).orElseThrow();
    }
}
