package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.OrderConversionRequest;
import com.serp.web.dto.SourceDocumentDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 161 FAZ 9 — "Satın Alma Belge Eşleştirme Motoru" (SAS→GİRS→GFAT) uçtan uca
 * doğrulaması. FAZ 1'den FAZ 8'e kadar tek tek eklenen parçaları GERÇEK bir belge zincirinde
 * BİRLİKTE çalışır halde kilitler (her FAZ'ın kendi izole testinin YERİNE değil, EK olarak):
 *
 * <ol>
 *   <li>Satın Alma Siparişi (fiziksel + HİZMET kalem) — Belge Çağır listesinde HİZMET kalemi
 *       DELIVERY_NOTE hedefinde GÖRÜNMEZ (FAZ 6).</li>
 *   <li>Fiziksel kalemin BİR KISMI (Belge Çağır ile) Mal Kabul İrsaliyesi'ne aktarılır
 *       (PurchaseOrderToDeliveryNoteService — FAZ 1).</li>
 *   <li>İrsaliyenin BİR KISMI (Belge Çağır ile) doğrudan faturaya aktarılır — irsaliye OPEN
 *       kalır, kalan miktar izlenir (DeliveryNoteToInvoiceService kısmi overload — FAZ 1/2).</li>
 *   <li>Kısmen faturalanmış irsaliye TAMAMEN iptal EDİLEMEZ (FAZ 4).</li>
 *   <li>HİZMET kalemi yalnızca irsaliyesiz doğrudan Sipariş→Fatura zincirinde faturalanır
 *       (PurchaseOrderToInvoiceService — FAZ 6 ile tutarlı).</li>
 * </ol>
 */
@SpringBootTest
@Transactional
class ProcurementDocumentMatchingEndToEndTest {

    private static final Long COMPANY = 1L;

    @Autowired SourceDocumentService sourceDocumentService;
    @Autowired PurchaseOrderToDeliveryNoteService purchaseOrderToDeliveryNoteService;
    @Autowired PurchaseOrderToInvoiceService purchaseOrderToInvoiceService;
    @Autowired DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired com.serp.repository.ProductTypeRepository productTypeRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;

    @Test
    void fullChain_partialReceiveThenPartialInvoice_lockedCancel_directServiceInvoice() {
        Supplier supplier = persistSupplier("TED-E2E-1");
        Product physical = persistProduct("URN-E2E-MAL");
        Product service = persistProduct("URN-E2E-HIZ");
        // Hizmet davranışı artık sabit "HIZMET" koduna değil, tipin is_service bayrağına bağlı.
        com.serp.domain.inventory.ProductType serviceType = new com.serp.domain.inventory.ProductType();
        serviceType.setCompanyId(COMPANY);
        serviceType.setCode("TST-SVC-E2E");
        serviceType.setName("Test Hizmet E2E");
        serviceType.setIsService(true);
        productTypeRepository.save(serviceType);
        service.setProductType("TST-SVC-E2E");
        productRepository.save(service);
        Warehouse warehouse = persistWarehouse();
        Long userId = persistUser("e2e.user");

        PurchaseOrder order = new PurchaseOrder();
        order.setCompanyId(COMPANY);
        order.setSupplierId(supplier.getId());
        order.setWarehouseId(warehouse.getId());
        order.setOrderDate(LocalDate.now());
        order.setCreatedAt(java.time.LocalDateTime.now());
        order.setUpdatedAt(java.time.LocalDateTime.now());
        order.setStatus(PurchaseOrderStatus.APPROVED);
        order.setOrderNumber("SAS-E2E-" + supplier.getSupplierCode());
        order.setCurrency("TRY");

        PurchaseOrderItem physicalItem = new PurchaseOrderItem();
        physicalItem.setProductId(physical.getId());
        physicalItem.setQuantity(new BigDecimal("10"));
        physicalItem.setUnitPrice(new BigDecimal("40"));
        physicalItem.setVatRate(new BigDecimal("20"));
        physicalItem.setOrder(order);
        order.getItems().add(physicalItem);

        PurchaseOrderItem serviceItem = new PurchaseOrderItem();
        serviceItem.setProductId(service.getId());
        serviceItem.setQuantity(new BigDecimal("2"));
        serviceItem.setUnitPrice(new BigDecimal("100"));
        serviceItem.setVatRate(new BigDecimal("20"));
        serviceItem.setOrder(order);
        order.getItems().add(serviceItem);

        PurchaseOrder savedOrder = purchaseOrderRepository.save(order);
        Long physicalItemId = savedOrder.getItems().stream()
                .filter(i -> i.getProductId().equals(physical.getId())).findFirst().orElseThrow().getId();

        // 1) bkz. FAZ 6 - Belge Çağır (DELIVERY_NOTE hedefi): HİZMET kalemi GÖRÜNMEZ.
        List<SourceDocumentDto.Group> dnGroups = sourceDocumentService.available(
                COMPANY, SourceDocumentService.TargetType.DELIVERY_NOTE, supplier.getId(), null,
                com.serp.domain.common.Direction.PURCHASE);
        SourceDocumentDto orderDoc = dnGroups.get(0).getDocuments().stream()
                .filter(d -> d.getId().equals(savedOrder.getId())).findFirst().orElseThrow();
        assertThat(orderDoc.getLines()).hasSize(1);
        assertThat(orderDoc.getLines().get(0).getProductId()).isEqualTo(physical.getId());

        // 2) bkz. FAZ 1 - siparişin 10 biriminin yalnızca 6'sı Mal Kabul İrsaliyesi'ne aktarılır.
        OrderConversionRequest dnReq = new OrderConversionRequest();
        dnReq.setDocumentDate(LocalDate.now());
        // bkz. PROGRESS madde 165/166'nın canlı bulgusu - "Dönüştür" artık gerçek İrsaliye formuyla
        // AYNI field_definitions doğrulamasından geçiyor; COMPANY=1'de actual_ship_date zorunlu.
        dnReq.setActualShipDate(java.time.LocalDateTime.now());
        OrderConversionRequest.Line dnLine = new OrderConversionRequest.Line();
        dnLine.setOrderItemId(physicalItemId);
        dnLine.setQuantity(new BigDecimal("6"));
        dnReq.getLines().add(dnLine);
        DeliveryNote deliveryNote = purchaseOrderToDeliveryNoteService.convert(COMPANY, userId, savedOrder.getId(), dnReq);
        assertThat(deliveryNote.getItems()).hasSize(1);
        assertThat(deliveryNote.getItems().get(0).getQuantity()).isEqualByComparingTo("6");
        Long dnItemId = deliveryNote.getItems().get(0).getId();

        // 3) bkz. FAZ 1/2 - irsaliyenin 6 biriminin yalnızca 3'ü faturaya aktarılır (kısmi).
        PurchaseInvoice invoice1 = deliveryNoteToInvoiceService.convertToPurchaseInvoice(
                List.of(deliveryNote.getId()), LocalDate.now(), Map.of(dnItemId, new BigDecimal("3")));
        assertThat(invoice1.getNetTotal()).isEqualByComparingTo("120.00"); // 3 x 40

        DeliveryNote reloadedAfterPartialInvoice = deliveryNoteRepository.findById(deliveryNote.getId()).orElseThrow();
        assertThat(reloadedAfterPartialInvoice.getStatus()).isEqualTo(DeliveryNoteStatus.OPEN);

        purchaseInvoiceService.approve(invoice1.getId(), userId);
        DeliveryNote reloadedAfterApprove = deliveryNoteRepository.findById(deliveryNote.getId()).orElseThrow();
        assertThat(reloadedAfterApprove.getItems().get(0).getInvoicedQuantity()).isEqualByComparingTo("3");
        assertThat(reloadedAfterApprove.getItems().get(0).getRemainingInvoiceQuantity()).isEqualByComparingTo("3");
        assertThat(reloadedAfterApprove.getStatus()).isEqualTo(DeliveryNoteStatus.OPEN);

        // 4) bkz. FAZ 4 - kısmen faturalanmış irsaliye TAMAMEN iptal edilemez.
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> deliveryNoteService.cancel(deliveryNote.getId())))
                .isInstanceOf(BusinessRuleViolationException.class);

        // 5) bkz. FAZ 6 - HİZMET kalemi yalnızca irsaliyesiz doğrudan Sipariş→Fatura zincirinde
        // faturalanır (irsaliye hiç oluşturulmadan doğrudan).
        PurchaseInvoice serviceInvoice = purchaseOrderToInvoiceService.convert(COMPANY, userId, savedOrder.getId(),
                requestFor(serviceItemIdOf(savedOrder, service), new BigDecimal("2")));
        assertThat(serviceInvoice.getItems()).hasSize(1);
        assertThat(serviceInvoice.getItems().get(0).getProductId()).isEqualTo(service.getId());
        assertThat(serviceInvoice.getNetTotal()).isEqualByComparingTo("200.00"); // 2 x 100
    }

    private static Long serviceItemIdOf(PurchaseOrder order, Product service) {
        return order.getItems().stream().filter(i -> i.getProductId().equals(service.getId()))
                .findFirst().orElseThrow().getId();
    }

    private static OrderConversionRequest requestFor(Long orderItemId, BigDecimal quantity) {
        OrderConversionRequest req = new OrderConversionRequest();
        req.setDocumentDate(LocalDate.now());
        OrderConversionRequest.Line line = new OrderConversionRequest.Line();
        line.setOrderItemId(orderItemId);
        line.setQuantity(quantity);
        req.getLines().add(line);
        return req;
    }

    private Supplier persistSupplier(String code) {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode(code);
        s.setCompanyName("Test Tedarikçi " + code);
        return supplierRepository.save(s);
    }

    private Product persistProduct(String code) {
        Product p = new Product();
        p.setSalesVatRate(new java.math.BigDecimal("20"));
        p.setPurchaseVatRate(new java.math.BigDecimal("20"));
        p.setCompanyId(COMPANY);
        p.setStockCode(code);
        p.setProductName("Test Urun " + code);
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("100"));
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Test Depo E2E");
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }

    private Long persistUser(String username) {
        com.serp.domain.user.User user = new com.serp.domain.user.User();
        user.setCompanyId(COMPANY);
        user.setUsername(username);
        user.setFullName("Test User");
        user.setRole(com.serp.domain.user.UserRole.MUHASEBECI);
        return userRepository.save(user).getId();
    }
}
