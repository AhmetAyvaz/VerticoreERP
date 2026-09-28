package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.inventory.Product;
import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.report.ExchangeRate;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ExchangeRateRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SupplierRepository;
import com.serp.web.dto.SourceDocumentDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 155 FAZ 2 — "Belge Çağır" kaynak listesi (SourceDocumentService).
 */
@SpringBootTest
@Transactional
class SourceDocumentServiceF2Test {

    private static final Long COMPANY = 1L;

    @Autowired SourceDocumentService service;
    @Autowired SalesOfferRepository salesOfferRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired com.serp.repository.ProductTypeRepository productTypeRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ExchangeRateRepository exchangeRateRepository;

    @Test
    void acceptedOfferWithRemainingLinesShowsForOrderTarget() {
        Customer c = customer("SD1");
        Product p = product("SDP1");
        SalesOffer o = new SalesOffer();
        o.setCompanyId(COMPANY);
        o.setCustomerId(c.getId());
        o.setOfferDate(LocalDate.now());
        o.setCreatedAt(java.time.LocalDateTime.now());
        o.setUpdatedAt(java.time.LocalDateTime.now());
        o.setStatus(OfferStatus.ACCEPTED);
        o.setOfferNumber("TEK-F2-" + c.getCustomerCode());
        o.setCurrency("TRY");
        SalesOfferItem it = new SalesOfferItem();
        it.setVatRate(new java.math.BigDecimal("20"));
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("100"));
        it.setUnitPrice(new BigDecimal("50"));
        it.setVatRate(new BigDecimal("20"));
        it.setOrderedQuantity(new BigDecimal("30")); // 70 kalan
        it.setOffer(o);
        o.getItems().add(it);
        SalesOffer saved = salesOfferRepository.save(o);

        List<SourceDocumentDto.Group> groups =
                service.available(COMPANY, SourceDocumentService.TargetType.ORDER, c.getId(), "TRY");
        assertThat(groups).hasSize(1);
        SourceDocumentDto.Group g = groups.get(0);
        assertThat(g.getSourceType()).isEqualTo("OFFER");
        SourceDocumentDto doc = g.getDocuments().stream()
                .filter(d -> d.getId().equals(saved.getId())).findFirst().orElseThrow();
        assertThat(doc.getLines()).hasSize(1);
        assertThat(doc.getLines().get(0).getRemainingQuantity()).isEqualByComparingTo("70");
        assertThat(doc.getFulfilledPercent()).isEqualByComparingTo("30");
    }

    @Test
    void fullyConsumedOfferDoesNotShow() {
        Customer c = customer("SD2");
        Product p = product("SDP2");
        SalesOffer o = new SalesOffer();
        o.setCompanyId(COMPANY);
        o.setCustomerId(c.getId());
        o.setOfferDate(LocalDate.now());
        o.setCreatedAt(java.time.LocalDateTime.now());
        o.setUpdatedAt(java.time.LocalDateTime.now());
        o.setStatus(OfferStatus.ACCEPTED);
        o.setOfferNumber("TEK-F2-" + c.getCustomerCode());
        SalesOfferItem it = new SalesOfferItem();
        it.setVatRate(new java.math.BigDecimal("20"));
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("5"));
        it.setOrderedQuantity(new BigDecimal("10"));
        it.setOffer(o);
        o.getItems().add(it);
        SalesOffer saved = salesOfferRepository.save(o);

        List<SourceDocumentDto.Group> groups =
                service.available(COMPANY, SourceDocumentService.TargetType.ORDER, c.getId(), null);
        assertThat(groups.get(0).getDocuments().stream().map(SourceDocumentDto::getId))
                .doesNotContain(saved.getId());
    }

    @Test
    void invoiceTargetHasTwoGroups() {
        List<SourceDocumentDto.Group> groups =
                service.available(COMPANY, SourceDocumentService.TargetType.INVOICE, null, null);
        assertThat(groups).hasSize(2);
        assertThat(groups).extracting(SourceDocumentDto.Group::getSourceType)
                .containsExactly("DELIVERY_NOTE", "ORDER");
    }

    // ─────────────────────────── PROGRESS madde 161 FAZ 1 (satın alma paritesi) ───────────────────────────

    @Test
    void approvedPurchaseOrderWithRemainingReceiveQtyShowsForDeliveryNoteTargetPurchaseDirection() {
        Supplier s = supplier("SD-PO1");
        Product p = product("SDP-PO1");
        PurchaseOrder o = new PurchaseOrder();
        o.setCompanyId(COMPANY);
        o.setSupplierId(s.getId());
        o.setOrderDate(LocalDate.now());
        o.setCreatedAt(java.time.LocalDateTime.now());
        o.setUpdatedAt(java.time.LocalDateTime.now());
        o.setStatus(PurchaseOrderStatus.APPROVED);
        o.setOrderNumber("SAS-F2-" + s.getSupplierCode());
        o.setCurrency("TRY");
        PurchaseOrderItem it = new PurchaseOrderItem();
        it.setVatRate(new java.math.BigDecimal("20"));
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("100"));
        it.setUnitPrice(new BigDecimal("40"));
        it.setVatRate(new BigDecimal("20"));
        it.setReceivedQuantity(new BigDecimal("30")); // 70 kalan
        it.setOrder(o);
        o.getItems().add(it);
        PurchaseOrder saved = purchaseOrderRepository.save(o);

        List<SourceDocumentDto.Group> groups = service.available(
                COMPANY, SourceDocumentService.TargetType.DELIVERY_NOTE, s.getId(), "TRY", Direction.PURCHASE);
        assertThat(groups).hasSize(1);
        SourceDocumentDto.Group g = groups.get(0);
        assertThat(g.getSourceType()).isEqualTo("ORDER");
        SourceDocumentDto doc = g.getDocuments().stream()
                .filter(d -> d.getId().equals(saved.getId())).findFirst().orElseThrow();
        assertThat(doc.getLines()).hasSize(1);
        assertThat(doc.getLines().get(0).getRemainingQuantity()).isEqualByComparingTo("70");
    }

    @Test
    void fullyReceivedPurchaseOrderDoesNotShowForDeliveryNoteTarget() {
        Supplier s = supplier("SD-PO2");
        Product p = product("SDP-PO2");
        PurchaseOrder o = new PurchaseOrder();
        o.setCompanyId(COMPANY);
        o.setSupplierId(s.getId());
        o.setOrderDate(LocalDate.now());
        o.setCreatedAt(java.time.LocalDateTime.now());
        o.setUpdatedAt(java.time.LocalDateTime.now());
        o.setStatus(PurchaseOrderStatus.APPROVED);
        o.setOrderNumber("SAS-F2-" + s.getSupplierCode());
        PurchaseOrderItem it = new PurchaseOrderItem();
        it.setVatRate(new java.math.BigDecimal("20"));
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("5"));
        it.setReceivedQuantity(new BigDecimal("10"));
        it.setOrder(o);
        o.getItems().add(it);
        PurchaseOrder saved = purchaseOrderRepository.save(o);

        List<SourceDocumentDto.Group> groups = service.available(
                COMPANY, SourceDocumentService.TargetType.DELIVERY_NOTE, s.getId(), null, Direction.PURCHASE);
        assertThat(groups.get(0).getDocuments().stream().map(SourceDocumentDto::getId))
                .doesNotContain(saved.getId());
    }

    @Test
    void invoiceTargetHasTwoGroupsForPurchaseDirection() {
        List<SourceDocumentDto.Group> groups = service.available(
                COMPANY, SourceDocumentService.TargetType.INVOICE, null, null, Direction.PURCHASE);
        assertThat(groups).hasSize(2);
        assertThat(groups).extracting(SourceDocumentDto.Group::getSourceType)
                .containsExactly("DELIVERY_NOTE", "ORDER");
    }

    @Test
    void purchaseDirectionRejectsOrderTarget() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.available(
                        COMPANY, SourceDocumentService.TargetType.ORDER, null, null, Direction.PURCHASE))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    // ─────────────────────────── PROGRESS madde 161 FAZ 3 (kur dönüşümü) ───────────────────────────

    @Test
    void crossCurrencyPurchaseOrder_convertsUnitPriceAndKeepsOriginal() {
        seedRate("ZZT", LocalDate.now(), "10.00"); // 1 ZZT = 10 TRY (kurgusal test para birimi)
        Supplier s = supplier("SD-PO3");
        Product p = product("SDP-PO3");
        PurchaseOrder o = new PurchaseOrder();
        o.setCompanyId(COMPANY);
        o.setSupplierId(s.getId());
        o.setOrderDate(LocalDate.now());
        o.setCreatedAt(java.time.LocalDateTime.now());
        o.setUpdatedAt(java.time.LocalDateTime.now());
        o.setStatus(PurchaseOrderStatus.APPROVED);
        o.setOrderNumber("SAS-F3-" + s.getSupplierCode());
        o.setCurrency("ZZT");
        PurchaseOrderItem it = new PurchaseOrderItem();
        it.setVatRate(new java.math.BigDecimal("20"));
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("5")); // 5 ZZT
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        purchaseOrderRepository.save(o);

        // Hedef fatura TRY - kaynak sipariş ZZT: sert engel yerine dönüştürülmeli.
        List<SourceDocumentDto.Group> groups = service.available(
                COMPANY, SourceDocumentService.TargetType.INVOICE, s.getId(), "TRY", Direction.PURCHASE);
        SourceDocumentDto.Group orderGroup = groups.stream()
                .filter(g -> "ORDER".equals(g.getSourceType())).findFirst().orElseThrow();
        SourceDocumentDto.Line line = orderGroup.getDocuments().get(0).getLines().get(0);
        assertThat(line.getOriginalCurrency()).isEqualTo("ZZT");
        assertThat(line.getOriginalUnitPrice()).isEqualByComparingTo("5");
        assertThat(line.getUnitPrice()).isEqualByComparingTo("50.0000"); // 5 ZZT × 10 TRY/ZZT
    }

    @Test
    void sameCurrencyPurchaseOrder_doesNotSetOriginalCurrency() {
        Supplier s = supplier("SD-PO4");
        Product p = product("SDP-PO4");
        PurchaseOrder o = new PurchaseOrder();
        o.setCompanyId(COMPANY);
        o.setSupplierId(s.getId());
        o.setOrderDate(LocalDate.now());
        o.setCreatedAt(java.time.LocalDateTime.now());
        o.setUpdatedAt(java.time.LocalDateTime.now());
        o.setStatus(PurchaseOrderStatus.APPROVED);
        o.setOrderNumber("SAS-F3-" + s.getSupplierCode());
        o.setCurrency("TRY");
        PurchaseOrderItem it = new PurchaseOrderItem();
        it.setVatRate(new java.math.BigDecimal("20"));
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("5"));
        it.setOrder(o);
        o.getItems().add(it);
        purchaseOrderRepository.save(o);

        List<SourceDocumentDto.Group> groups = service.available(
                COMPANY, SourceDocumentService.TargetType.INVOICE, s.getId(), "TRY", Direction.PURCHASE);
        SourceDocumentDto.Group orderGroup = groups.stream()
                .filter(g -> "ORDER".equals(g.getSourceType())).findFirst().orElseThrow();
        SourceDocumentDto.Line line = orderGroup.getDocuments().stream()
                .filter(d -> d.getNumber().equals(o.getOrderNumber()))
                .findFirst().orElseThrow().getLines().get(0);
        assertThat(line.getOriginalCurrency()).isNull();
        assertThat(line.getUnitPrice()).isEqualByComparingTo("5");
    }

    // ─────────────────────────── PROGRESS madde 161 FAZ 6 (HİZMET kalem filtreleme) ───────────────────────────

    @Test
    void serviceItem_isHiddenFromDeliveryNoteTarget_butVisibleForDirectInvoiceTarget() {
        Supplier s = supplier("SD-PO5");
        Product physical = product("SDP-PO5-MAL");
        Product serviceProduct = product("SDP-PO5-HIZ");
        // Hizmet davranışı artık sabit "HIZMET" koduna değil, tipin is_service bayrağına bağlı.
        com.serp.domain.inventory.ProductType serviceType = new com.serp.domain.inventory.ProductType();
        serviceType.setCompanyId(COMPANY);
        serviceType.setCode("TST-SVC-F2");
        serviceType.setName("Test Hizmet F2");
        serviceType.setIsService(true);
        productTypeRepository.save(serviceType);
        serviceProduct.setProductType("TST-SVC-F2");
        productRepository.save(serviceProduct);

        PurchaseOrder o = new PurchaseOrder();
        o.setCompanyId(COMPANY);
        o.setSupplierId(s.getId());
        o.setOrderDate(LocalDate.now());
        o.setCreatedAt(java.time.LocalDateTime.now());
        o.setUpdatedAt(java.time.LocalDateTime.now());
        o.setStatus(PurchaseOrderStatus.APPROVED);
        o.setOrderNumber("SAS-F6-" + s.getSupplierCode());
        o.setCurrency("TRY");

        PurchaseOrderItem physicalItem = new PurchaseOrderItem();

        physicalItem.setVatRate(new java.math.BigDecimal("20"));
        physicalItem.setProductId(physical.getId());
        physicalItem.setQuantity(new BigDecimal("10"));
        physicalItem.setUnitPrice(new BigDecimal("40"));
        physicalItem.setOrder(o);
        o.getItems().add(physicalItem);

        PurchaseOrderItem serviceItem = new PurchaseOrderItem();

        serviceItem.setVatRate(new java.math.BigDecimal("20"));
        serviceItem.setProductId(serviceProduct.getId());
        serviceItem.setQuantity(new BigDecimal("5"));
        serviceItem.setUnitPrice(new BigDecimal("100"));
        serviceItem.setOrder(o);
        o.getItems().add(serviceItem);

        PurchaseOrder saved = purchaseOrderRepository.save(o);

        // DELIVERY_NOTE hedefinde: yalnız fiziksel kalem görünür, HİZMET kalemi FİLTRELENİR.
        List<SourceDocumentDto.Group> dnGroups = service.available(
                COMPANY, SourceDocumentService.TargetType.DELIVERY_NOTE, s.getId(), null, Direction.PURCHASE);
        SourceDocumentDto doc = dnGroups.get(0).getDocuments().stream()
                .filter(d -> d.getId().equals(saved.getId())).findFirst().orElseThrow();
        assertThat(doc.getLines()).hasSize(1);
        assertThat(doc.getLines().get(0).getProductId()).isEqualTo(physical.getId());

        // INVOICE (irsaliyesiz doğrudan) hedefinde: HİZMET kalemi de görünür (yalnız bu zincirde faturalanır).
        List<SourceDocumentDto.Group> invGroups = service.available(
                COMPANY, SourceDocumentService.TargetType.INVOICE, s.getId(), null, Direction.PURCHASE);
        SourceDocumentDto.Group orderGroup = invGroups.stream()
                .filter(g -> "ORDER".equals(g.getSourceType())).findFirst().orElseThrow();
        SourceDocumentDto invDoc = orderGroup.getDocuments().stream()
                .filter(d -> d.getId().equals(saved.getId())).findFirst().orElseThrow();
        assertThat(invDoc.getLines()).extracting(SourceDocumentDto.Line::getProductId)
                .containsExactlyInAnyOrder(physical.getId(), serviceProduct.getId());
    }

    private void seedRate(String code, LocalDate date, String rate) {
        ExchangeRate r = new ExchangeRate();
        r.setCurrencyCode(code);
        r.setRateDate(date);
        r.setSellingRate(new BigDecimal(rate));
        exchangeRateRepository.saveAndFlush(r);
    }

    private Supplier supplier(String code) {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode(code);
        s.setCompanyName("Test " + code);
        return supplierRepository.save(s);
    }

    private Customer customer(String code) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode(code);
        c.setCompanyName("Test " + code);
        return customerRepository.save(c);
    }

    private Product product(String code) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode(code);
        p.setProductName("Test " + code);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("50"));
        p.setPurchasePrice(new BigDecimal("40"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }
}
