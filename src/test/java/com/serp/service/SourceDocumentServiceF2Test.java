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
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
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
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired SupplierRepository supplierRepository;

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
