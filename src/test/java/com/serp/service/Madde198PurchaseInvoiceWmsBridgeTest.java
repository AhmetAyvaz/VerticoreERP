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
import com.serp.domain.purchase.Supplier;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.wms.WmsInboundService;
import com.serp.web.dto.OrderConversionRequest;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 198 - canlı bulgu (bug-hunting fork'u, 27. tur): madde 196/197'nin satış
 * tarafında kapattığı "WMS staging açık depoda köprü fiziksel olaydan ÖNCE koşulsuz çalışıyor"
 * hatasının satın alma tarafındaki simetriği - ama TERS yönde bir hasar veriyordu: doğrudan
 * (İrsaliyesiz) Satın Alma Faturası onayında {@code receivedQuantity} WMS Mal Kabul GERÇEKTEN
 * tamamlanmadan/kısmi kabul edilmeden/iptal edilmeden ÖNCE tam miktara kalıcı olarak
 * sabitleniyordu - WMS'in gerçek sonucu (kısmi kabul, iptal) bu değeri hiçbir zaman düzeltmiyordu.
 */
@SpringBootTest
@Transactional
class Madde198PurchaseInvoiceWmsBridgeTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseOrderToInvoiceService purchaseOrderToInvoiceService;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired WmsInboundService wmsInboundService;
    @Autowired WmsDocumentRelationRepository wmsDocumentRelationRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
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
    void directPurchaseInvoiceApproval_onStagingWarehouse_doesNotFixReceivedQty_wmsPartialCompletionDoes() {
        mockIntegrator();
        Supplier supplier = persistSupplier();
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();
        warehouse.setHasInboundStaging(true);
        warehouse = warehouseRepository.saveAndFlush(warehouse);

        PurchaseOrder order = new PurchaseOrder();
        order.setCompanyId(COMPANY);
        order.setSupplierId(supplier.getId());
        order.setWarehouseId(warehouse.getId());
        order.setOrderDate(LocalDate.now());
        order.setCreatedAt(java.time.LocalDateTime.now());
        order.setUpdatedAt(java.time.LocalDateTime.now());
        order.setStatus(PurchaseOrderStatus.APPROVED);
        order.setOrderNumber("M198-PO-" + (seq++));
        order.setCurrency("TRY");
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("30"));
        item.setVatRate(new BigDecimal("20"));
        item.setOrder(order);
        order.getItems().add(item);
        PurchaseOrder savedOrder = purchaseOrderRepository.save(order);
        Long orderItemId = savedOrder.getItems().get(0).getId();

        OrderConversionRequest req = new OrderConversionRequest();
        req.setDocumentDate(LocalDate.now());
        OrderConversionRequest.Line line = new OrderConversionRequest.Line();
        line.setOrderItemId(orderItemId);
        line.setQuantity(new BigDecimal("10"));
        req.getLines().add(line);
        PurchaseInvoice invoice = purchaseOrderToInvoiceService.convert(COMPANY, 1L, savedOrder.getId(), req);
        boundary();

        purchaseInvoiceService.approve(invoice.getId(), 1L);
        boundary();

        // BUG fixed: doğrudan fatura onayı staging açık depoda receivedQuantity/sipariş durumuna
        // HİÇ dokunmadı - fiziksel mal kabul WMS'te henüz gerçekleşmedi.
        PurchaseOrder afterApprove = purchaseOrderRepository.findById(savedOrder.getId()).orElseThrow();
        assertThat(afterApprove.getItems().get(0).getReceivedQuantity()).isEqualByComparingTo("0");
        assertThat(afterApprove.getStatus()).isEqualTo(PurchaseOrderStatus.APPROVED);

        purchaseInvoiceService.sendToGib(invoice.getId(), 1L);
        purchaseInvoiceService.confirmEfatura(invoice.getId(), 1L, null);
        boundary();

        // Hâlâ sabitlenmedi - WMS taslağı şimdi PENDING durumda oluştu.
        assertThat(purchaseOrderRepository.findById(savedOrder.getId()).orElseThrow()
                .getItems().get(0).getReceivedQuantity()).isEqualByComparingTo("0");

        Long inboundHeaderId = wmsDocumentRelationRepository
                .findByRelatedDocumentTypeAndRelatedDocumentId(DocumentChainService.PURCHASE_INVOICE, invoice.getId())
                .stream().findFirst().map(r -> r.getInboundId()).orElseThrow();
        WmsInboundHeader draft = wmsInboundService.get(COMPANY, inboundHeaderId);
        assertThat(draft.getItems().get(0).getSourceOrderItemId()).isEqualTo(orderItemId);
        Long wmsItemId = draft.getItems().get(0).getId();

        // Kısmi kabul: 10 beklenirken yalnızca 6 fiilen kabul edildi.
        wmsInboundService.setAcceptedQuantity(COMPANY, inboundHeaderId, wmsItemId, new BigDecimal("6"));
        wmsInboundService.complete(COMPANY, inboundHeaderId);
        boundary();

        // BUG fixed: sipariş GERÇEK kabul edilen 6'yı kullanır (faturanın nominal 10'u DEĞİL) -
        // eskiden burası hep 10 kalırdı (hayalet 4 birim "alınmış" görünürdü).
        PurchaseOrder afterComplete = purchaseOrderRepository.findById(savedOrder.getId()).orElseThrow();
        assertThat(afterComplete.getItems().get(0).getReceivedQuantity()).isEqualByComparingTo("6");

        wmsInboundService.cancel(COMPANY, inboundHeaderId);
        boundary();

        PurchaseOrder afterCancel = purchaseOrderRepository.findById(savedOrder.getId()).orElseThrow();
        assertThat(afterCancel.getItems().get(0).getReceivedQuantity()).isEqualByComparingTo("0");
    }

    private Supplier persistSupplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M198-SUP-" + (seq++));
        s.setCompanyName("M198 Test Tedarikci");
        return supplierRepository.save(s);
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M198-" + (seq++));
        p.setProductName("M198 Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M198 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
