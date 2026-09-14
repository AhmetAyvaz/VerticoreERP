package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.order.SalesOrderStatus;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.wms.WmsInboundService;
import com.serp.service.wms.WmsOutboundService;
import com.serp.web.dto.OrderConversionRequest;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): WMS Sevkiyat/Mal Kabul
 * Zemini (staging) açık depolarda, {@code DeliveryNoteService#approve} fiziksel sevkiyat/kabul
 * GERÇEKLEŞMEDEN ÖNCE (WMS fişi hâlâ PENDING'ken) sipariş rezervasyonunu/qty_on_way'i koşulsuz
 * çözüyordu - kanıtlanmış, ölçülebilir aşırı satış riski (`INV_ALLOW_NEGATIVE_STOCK=BLOCK`
 * politikasını bile atlatıyordu). Artık rezervasyon çözümü İrsaliye onayından WMS'in GERÇEK
 * fiziksel Sevkiyat/Mal Kabul anına taşındı - bu test o köprüyü uçtan uca doğrular.
 */
@SpringBootTest
@Transactional
class Madde196WmsOrderFulfillmentBridgeTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired PurchaseOrderService purchaseOrderService;
    @Autowired SalesOrderToDeliveryNoteService salesOrderToDeliveryNoteService;
    @Autowired PurchaseOrderToDeliveryNoteService purchaseOrderToDeliveryNoteService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired WmsOutboundService wmsOutboundService;
    @Autowired WmsInboundService wmsInboundService;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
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
    void wmsOutboundDispatch_releasesReservationAndFulfillsOrder_deliveryNoteApprovalDoesNotTouchIt() {
        mockIntegrator();
        Customer c = customer();
        Product p = product();
        Warehouse w = warehouse();
        w.setHasOutboundStaging(true);
        w = warehouseRepository.saveAndFlush(w);

        SalesOrder order = salesOrderService.create(COMPANY, 1L, salesOrder(c, w, p, "12"));
        salesOrderService.submitForApproval(COMPANY, order.getId());
        salesOrderService.approve(COMPANY, order.getId());
        boundary();
        Long orderItemId = salesOrderRepository.findById(order.getId()).orElseThrow().getItems().get(0).getId();
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("12");

        DeliveryNote dn = salesOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());
        boundary();
        // BUG fixed: DN onayı staging açık depoda rezervasyona/sipariş durumuna HİÇ dokunmadı.
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("12");
        assertThat(salesOrderRepository.findById(order.getId()).orElseThrow().getStatus())
                .isEqualTo(SalesOrderStatus.APPROVED);

        WmsOutboundHeader header = new WmsOutboundHeader();
        header.setWarehouseId(w.getId());
        WmsOutboundItem item = new WmsOutboundItem();
        item.setProductId(p.getId());
        item.setExpectedQty(new BigDecimal("12"));
        item.setSourceOrderItemId(orderItemId);
        WmsOutboundHeader created = wmsOutboundService.create(
                COMPANY, 1L, header, List.of(item), DocumentChainService.DELIVERY_NOTE, dn.getId());
        boundary();

        wmsOutboundService.dispatch(COMPANY, created.getId(), null, "34TEST34");
        boundary();

        // BUG fixed: rezervasyon artık GERÇEK fiziksel sevkiyat anında çözülüyor.
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("0");
        SalesOrder afterDispatch = salesOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterDispatch.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo("12");
        assertThat(afterDispatch.getStatus()).isEqualTo(SalesOrderStatus.FULFILLED);

        wmsOutboundService.cancel(COMPANY, created.getId());
        boundary();

        // Simetrik geri alma: sevkiyat iptal edilince rezervasyon geri kurulur.
        assertThat(fresh(p.getId()).getQtyReserved()).isEqualByComparingTo("12");
        SalesOrder afterCancel = salesOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterCancel.getItems().get(0).getDispatchedQuantity()).isEqualByComparingTo("0");
        assertThat(afterCancel.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
    }

    @Test
    void wmsInboundComplete_withPartialAcceptance_usesActualAcceptedQtyNotDeliveryNoteNominal() {
        mockIntegrator();
        Supplier s = supplier();
        Product p = product();
        Warehouse w = warehouse();
        w.setHasInboundStaging(true);
        w = warehouseRepository.saveAndFlush(w);

        PurchaseOrder order = purchaseOrderService.create(COMPANY, 1L, purchaseOrder(s, w, p, "20"));
        purchaseOrderService.submitForApproval(COMPANY, order.getId());
        purchaseOrderService.approve(COMPANY, order.getId());
        boundary();
        Long orderItemId = purchaseOrderRepository.findById(order.getId()).orElseThrow().getItems().get(0).getId();
        assertThat(fresh(p.getId()).getQtyOnWay()).isEqualByComparingTo("20");

        DeliveryNote dn = purchaseOrderToDeliveryNoteService.convert(COMPANY, 1L, order.getId(), dnRequiredFields());
        boundary();
        deliveryNoteService.submitForApproval(dn.getId());
        deliveryNoteService.approve(dn.getId());
        boundary();
        // BUG fixed: DN onayı staging açık depoda qty_on_way'e HİÇ dokunmadı.
        assertThat(fresh(p.getId()).getQtyOnWay()).isEqualByComparingTo("20");

        WmsInboundHeader header = new WmsInboundHeader();
        header.setWarehouseId(w.getId());
        WmsInboundItem item = new WmsInboundItem();
        item.setProductId(p.getId());
        item.setExpectedQty(new BigDecimal("20"));
        item.setSourceOrderItemId(orderItemId);
        WmsInboundHeader created = wmsInboundService.create(
                COMPANY, 1L, header, List.of(item), DocumentChainService.DELIVERY_NOTE, dn.getId());
        boundary();

        Long wmsItemId = created.getItems().get(0).getId();
        // Kısmi kabul: 20 beklenirken yalnızca 15 fiilen kabul edildi.
        wmsInboundService.setAcceptedQuantity(COMPANY, created.getId(), wmsItemId, new BigDecimal("15"));
        wmsInboundService.complete(COMPANY, created.getId());
        boundary();

        // BUG fixed: sipariş GERÇEK kabul edilen 15'i kullanır (İrsaliye'nin nominal 20'si DEĞİL).
        PurchaseOrder afterComplete = purchaseOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterComplete.getItems().get(0).getReceivedQuantity()).isEqualByComparingTo("15");
        assertThat(fresh(p.getId()).getQtyOnWay()).isEqualByComparingTo("5"); // 20 - 15

        wmsInboundService.cancel(COMPANY, created.getId());
        boundary();

        PurchaseOrder afterCancel = purchaseOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterCancel.getItems().get(0).getReceivedQuantity()).isEqualByComparingTo("0");
        assertThat(fresh(p.getId()).getQtyOnWay()).isEqualByComparingTo("20");
    }

    private OrderConversionRequest dnRequiredFields() {
        OrderConversionRequest req = new OrderConversionRequest();
        req.setVehiclePlate("34TEST34");
        req.setCarrierTaxNumber("11111111111");
        req.setActualShipDate(java.time.LocalDateTime.now());
        return req;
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

    private PurchaseOrder purchaseOrder(Supplier s, Warehouse w, Product p, String qty) {
        PurchaseOrder o = new PurchaseOrder();
        o.setSupplierId(s.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        PurchaseOrderItem it = new PurchaseOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal("30"));
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        return o;
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M196-CUS-" + (seq++));
        c.setCompanyName("M196 Test Musteri");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private Supplier supplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M196-SUP-" + (seq++));
        s.setCompanyName("M196 Test Tedarikci");
        return supplierRepository.saveAndFlush(s);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M196-" + (seq++));
        p.setProductName("M196 Test Urun");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("50"));
        p.setPurchasePrice(new BigDecimal("30"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M196 Depo " + (seq++));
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
