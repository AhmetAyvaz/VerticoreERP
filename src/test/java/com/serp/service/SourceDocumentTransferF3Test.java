package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOfferRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.SourceDocumentTransferRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 155 FAZ 3 — "Belge Çağır" aktarım orkestrasyonu. */
@SpringBootTest
@Transactional
class SourceDocumentTransferF3Test {

    private static final Long COMPANY = 1L;

    @Autowired SourceDocumentTransferService transferService;
    @Autowired SalesOfferRepository salesOfferRepository;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;

    @Test
    void transferOfferLinesToOrder_partialQuantity_setsSourceRefAndOrderedQuantity() {
        Customer c = customer("TF1");
        Product p = product("TFP1");
        Warehouse w = warehouse();
        SalesOffer offer = new SalesOffer();
        offer.setCompanyId(COMPANY);
        offer.setCustomerId(c.getId());
        offer.setOfferDate(LocalDate.now());
        offer.setCreatedAt(LocalDateTime.now());
        offer.setUpdatedAt(LocalDateTime.now());
        offer.setOfferNumber("TEK-F3-1");
        offer.setStatus(OfferStatus.ACCEPTED);
        offer.setCurrency("TRY");
        SalesOfferItem it = new SalesOfferItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("100"));
        it.setUnitPrice(new BigDecimal("50"));
        it.setVatRate(new BigDecimal("20"));
        it.setOffer(offer);
        offer.getItems().add(it);
        SalesOffer savedOffer = salesOfferRepository.saveAndFlush(offer);
        Long lineId = savedOffer.getItems().get(0).getId();

        SourceDocumentTransferRequest req = new SourceDocumentTransferRequest();
        req.setTargetType(SourceDocumentService.TargetType.ORDER);
        req.setWarehouseId(w.getId());
        SourceDocumentTransferRequest.Selection sel = new SourceDocumentTransferRequest.Selection();
        sel.setSourceType("OFFER");
        sel.setDocumentId(savedOffer.getId());
        SourceDocumentTransferRequest.Line l = new SourceDocumentTransferRequest.Line();
        l.setSourceLineId(lineId);
        l.setQuantity(new BigDecimal("40"));
        sel.getLines().add(l);
        req.getSelections().add(sel);

        var result = transferService.transfer(COMPANY, 1L, req);
        assertThat(result.targetType()).isEqualTo("ORDER");

        SalesOrder order = salesOrderRepository.findById(result.id()).orElseThrow();
        assertThat(order.getItems()).hasSize(1);
        assertThat(order.getItems().get(0).getQuantity()).isEqualByComparingTo("40");
        assertThat(order.getItems().get(0).getSourceOfferItemId()).isEqualTo(lineId);

        SalesOffer reload = salesOfferRepository.findById(savedOffer.getId()).orElseThrow();
        assertThat(reload.getItems().get(0).getOrderedQuantity()).isEqualByComparingTo("40");
        assertThat(reload.getStatus()).isEqualTo(OfferStatus.ACCEPTED); // kısmi → hâlâ açık
    }

    @Test
    void transferRejectsQuantityAboveRemaining() {
        Customer c = customer("TF2");
        Product p = product("TFP2");
        Warehouse w = warehouse();
        SalesOffer offer = new SalesOffer();
        offer.setCompanyId(COMPANY);
        offer.setCustomerId(c.getId());
        offer.setOfferDate(LocalDate.now());
        offer.setCreatedAt(LocalDateTime.now());
        offer.setUpdatedAt(LocalDateTime.now());
        offer.setOfferNumber("TEK-F3-2");
        offer.setStatus(OfferStatus.ACCEPTED);
        SalesOfferItem it = new SalesOfferItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("5"));
        it.setOffer(offer);
        offer.getItems().add(it);
        SalesOffer savedOffer = salesOfferRepository.saveAndFlush(offer);

        SourceDocumentTransferRequest req = new SourceDocumentTransferRequest();
        req.setTargetType(SourceDocumentService.TargetType.ORDER);
        req.setWarehouseId(w.getId());
        SourceDocumentTransferRequest.Selection sel = new SourceDocumentTransferRequest.Selection();
        sel.setSourceType("OFFER");
        sel.setDocumentId(savedOffer.getId());
        SourceDocumentTransferRequest.Line l = new SourceDocumentTransferRequest.Line();
        l.setSourceLineId(savedOffer.getItems().get(0).getId());
        l.setQuantity(new BigDecimal("50"));
        sel.getLines().add(l);
        req.getSelections().add(sel);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> transferService.transfer(COMPANY, 1L, req))
                .isInstanceOf(BusinessRuleViolationException.class);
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
        p.setCurrentStock(new BigDecimal("500"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Test Depo F3");
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        return warehouseRepository.save(w);
    }
}
