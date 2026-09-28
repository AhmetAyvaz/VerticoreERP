package com.serp.service.wms;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.wms.WmsDocumentRelation;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundStatus;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundStatus;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.DeliveryNoteService;
import com.serp.service.DocumentChainService;
import com.serp.service.PurchaseInvoiceService;
import com.serp.service.SalesInvoiceService;
import com.serp.domain.user.UserRole;
import com.serp.web.SalesInvoiceController;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. sohbet geçmişi - WMS depo "Operasyon Kuralları" checkbox canlı testi 3 gerçek bug
 * ortaya çıkardı: (1) hasInboundStaging=true depoda İrsaliye onayı + Mal Kabul tamamlama AYNI
 * fiziki hareketi İKİ KEZ sayıyordu, (2) aynı depoda İrsaliyesiz doğrudan Satın Alma Faturası
 * checkbox'ı tamamen ATLAYIP stoğu doğrudan artırıyordu, (3) simetrik olarak
 * hasOutboundStaging=true depoda İrsaliye onayı + Sevkiyat dispatch AYNI hareketi İKİ KEZ
 * düşürüyordu. Bu test, {@link WmsStagingGateService} ile yapılan düzeltmenin üçünü de kapattığını
 * ve normal (staging kapalı) depolarda eski davranışın DEĞİŞMEDİĞİNİ kilitler.
 */
@SpringBootTest
@Transactional
class WmsStagingGateFixTest {
    @org.springframework.beans.factory.annotation.Autowired com.serp.repository.CashBankAccountRepository cashBankAccountRepository;

    private static final Long COMPANY = 1L;

    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired SalesInvoiceController salesInvoiceController;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired WmsDocumentRelationRepository documentRelationRepository;
    @Autowired WmsInboundService wmsInboundService;
    @Autowired WmsOutboundService wmsOutboundService;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void deliveryNoteApprove_onInboundStagingWarehouse_deferStockToWmsKabul_noDoubleCount() {
        Product p = persistProduct("WMSFIX-IN-DN", BigDecimal.ZERO);
        Warehouse w = persistWarehouse(true, false);
        Supplier supplier = persistSupplier("WMSFIX-IN-DN");

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.PURCHASE);
        dn.setDeliveryNoteNumber("WMSFIX-GIRS-" + (seq++));
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(supplier.getId());
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("50"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);
        DeliveryNote saved = deliveryNoteService.create(dn);

        // bkz. WmsAutoDraftListener - İrsaliye oluşturulduğu anda (TASLAK'ta bile) PENDING taslak doğar.
        WmsInboundHeader draft = findLinkedInboundHeader(saved.getId());
        assertThat(draft.getStatus()).isEqualTo(WmsInboundStatus.PENDING);

        deliveryNoteService.submitForApproval(saved.getId());
        deliveryNoteService.approve(saved.getId());

        // BUG #1 fixed: onay stoğu KENDİSİ artırmamalı (Mal Kabul'e ertelenmiş).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(BigDecimal.ZERO);

        wmsInboundService.setAcceptedQuantity(COMPANY, draft.getId(), draft.getItems().get(0).getId(), new BigDecimal("10"));
        wmsInboundService.complete(COMPANY, draft.getId());

        // Mal Kabul tamamlanınca stok TAM OLARAK BİR KEZ artmalı (10, 20 değil).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
    }

    @Test
    void directPurchaseInvoiceConfirm_onInboundStagingWarehouse_deferStockToWmsKabul_notBypassed() {
        Product p = persistProduct("WMSFIX-IN-INV", BigDecimal.ZERO);
        Warehouse w = persistWarehouse(true, false);
        Supplier supplier = persistSupplier("WMSFIX-IN-INV");

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("WMSFIX-ALS-" + (seq++));
        invoice.setSupplierId(supplier.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setEfaturaStatus(EfaturaStatus.NONE);
        invoice.setCurrency("TRY");
        invoice.setNetTotal(new BigDecimal("500"));
        invoice.setVatTotal(new BigDecimal("100"));
        invoice.setGrandTotal(new BigDecimal("600"));
        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        item.setPurchaseInvoice(invoice);
        invoice.getItems().add(item);
        PurchaseInvoice saved = purchaseInvoiceRepository.save(invoice);

        purchaseInvoiceService.approve(saved.getId(), 1L);

        // BUG #2 fixed: doğrudan (İrsaliyesiz) fatura da checkbox'ı ATLAYIP stoğu artırmamalı.
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(BigDecimal.ZERO);

        WmsInboundHeader draft = findLinkedInboundHeaderByType(DocumentChainService.PURCHASE_INVOICE, saved.getId());
        assertThat(draft.getStatus()).isEqualTo(WmsInboundStatus.PENDING);
        assertThat(draft.getWarehouseId()).isEqualTo(w.getId());
        assertThat(draft.getItems()).hasSize(1);
        assertThat(draft.getItems().get(0).getExpectedQty()).isEqualByComparingTo("5");
    }

    @Test
    void deliveryNoteApprove_onOutboundStagingWarehouse_deferStockToWmsSevkiyat_noDoubleDecrement() {
        Product p = persistProduct("WMSFIX-OUT-DN", new BigDecimal("30"));
        Warehouse w = persistWarehouse(false, true);
        Customer customer = persistCustomer("WMSFIX-OUT-DN");

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("WMSFIX-CIKS-" + (seq++));
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(customer.getId());
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("8"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);
        DeliveryNote saved = deliveryNoteService.create(dn);

        WmsOutboundHeader draft = findLinkedOutboundHeader(saved.getId());
        assertThat(draft.getStatus()).isEqualTo(WmsOutboundStatus.PENDING);

        deliveryNoteService.submitForApproval(saved.getId());
        deliveryNoteService.approve(saved.getId());

        // BUG #3 fixed: onay stoğu KENDİSİ düşürmemeli (Sevkiyat'a ertelenmiş).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("30");

        wmsOutboundService.dispatch(COMPANY, draft.getId(), null, "34TEST00");

        // Sevkiyat tamamlanınca stok TAM OLARAK BİR KEZ düşmeli (22, 14 değil).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("22");
    }

    @Test
    void directSalesInvoiceApprove_onOutboundStagingWarehouse_deferStockToWmsSevkiyat_notBypassed() {
        com.serp.support.CashDefaults.mark(cashBankAccountRepository, 1L, "SALES_STANDARD");
        Product p = persistProduct("WMSFIX-OUT-INV", new BigDecimal("20"));
        Warehouse w = persistWarehouse(false, true);
        Customer customer = persistCustomer("WMSFIX-OUT-INV");

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));

        InvoiceDto dto = new InvoiceDto();
        dto.setCustomerId(customer.getId());
        dto.setWarehouseId(w.getId());
        dto.setInvoiceDate(LocalDate.now());
        dto.setPaymentType("CASH");
        dto.setInvoiceProfile("EARSIV");
        dto.setInvoiceType("SATIS");
        InvoiceItemDto item = new InvoiceItemDto();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("4"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        dto.setItems(List.of(item));
        InvoiceDto created = salesInvoiceController.create(dto);

        salesInvoiceService.approve(created.getId(), 1L);

        // BUG #3'ün doğrudan-fatura simetriği: checkbox'ı ATLAYIP stoğu düşürmemeli.
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("20");

        WmsOutboundHeader draft = findLinkedOutboundHeaderByType(DocumentChainService.SALES_INVOICE, created.getId());
        assertThat(draft.getStatus()).isEqualTo(WmsOutboundStatus.PENDING);
        assertThat(draft.getItems()).hasSize(1);
        assertThat(draft.getItems().get(0).getExpectedQty()).isEqualByComparingTo("4");
    }

    /** bkz. sınıf yorumu - regresyon kilidi: staging KAPALI bir depoda eski davranış (İrsaliye
     * onayı stoğu doğrudan artırır) DEĞİŞMEMELİ. */
    @Test
    void deliveryNoteApprove_onNormalWarehouse_stillAppliesStockDirectly() {
        Product p = persistProduct("WMSFIX-NORMAL", BigDecimal.ZERO);
        Warehouse w = persistWarehouse(false, false);
        Supplier supplier = persistSupplier("WMSFIX-NORMAL");

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.PURCHASE);
        dn.setDeliveryNoteNumber("WMSFIX-NORM-" + (seq++));
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(supplier.getId());
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("7"));
        item.setUnitPrice(new BigDecimal("10"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);
        DeliveryNote saved = deliveryNoteService.create(dn);

        assertThat(documentRelationRepository
                .findByRelatedDocumentTypeAndRelatedDocumentId(DocumentChainService.DELIVERY_NOTE, saved.getId()))
                .isEmpty();

        deliveryNoteService.submitForApproval(saved.getId());
        deliveryNoteService.approve(saved.getId());

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("7");

        deliveryNoteService.cancel(saved.getId());
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    private WmsInboundHeader findLinkedInboundHeader(Long deliveryNoteId) {
        return findLinkedInboundHeaderByType(DocumentChainService.DELIVERY_NOTE, deliveryNoteId);
    }

    private WmsInboundHeader findLinkedInboundHeaderByType(String type, Long relatedId) {
        List<WmsDocumentRelation> relations =
                documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId(type, relatedId);
        assertThat(relations).as("beklenen WMS Mal Kabul taslağı bulunamadı").hasSize(1);
        return wmsInboundService.get(COMPANY, relations.get(0).getInboundId());
    }

    private WmsOutboundHeader findLinkedOutboundHeader(Long deliveryNoteId) {
        return findLinkedOutboundHeaderByType(DocumentChainService.DELIVERY_NOTE, deliveryNoteId);
    }

    private WmsOutboundHeader findLinkedOutboundHeaderByType(String type, Long relatedId) {
        List<WmsDocumentRelation> relations =
                documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId(type, relatedId);
        assertThat(relations).as("beklenen WMS Sevkiyat taslağı bulunamadı").hasSize(1);
        return wmsOutboundService.get(COMPANY, relations.get(0).getOutboundId());
    }

    private Product persistProduct(String code, BigDecimal initialStock) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode(code + "-" + (seq++));
        product.setProductName("Test Urun " + code);
        product.setUnit("ADET");
        product.setCurrentStock(initialStock);
        return productRepository.save(product);
    }

    @Test
    void deliveryNoteOnlyRule_directPurchaseInvoiceNeitherMovesStockNorCreatesWmsDraft() {
        Product p = persistProduct("WMSFIX-RULE-DN", BigDecimal.ZERO);
        Warehouse w = persistWarehouse(true, false);
        w.setInboundTriggerType(com.serp.domain.wms.WmsTriggerType.DELIVERY_NOTE);
        warehouseRepository.save(w);
        Supplier supplier = persistSupplier("WMSFIX-RULE-DN");

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("WMSFIX-KURAL-" + (seq++));
        invoice.setSupplierId(supplier.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setEfaturaStatus(EfaturaStatus.NONE);
        invoice.setCurrency("TRY");
        invoice.setNetTotal(new BigDecimal("500"));
        invoice.setVatTotal(new BigDecimal("100"));
        invoice.setGrandTotal(new BigDecimal("600"));
        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        item.setPurchaseInvoice(invoice);
        invoice.getItems().add(item);
        PurchaseInvoice saved = purchaseInvoiceRepository.save(invoice);

        purchaseInvoiceService.approve(saved.getId(), 1L);

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId(
                DocumentChainService.PURCHASE_INVOICE, saved.getId())).isEmpty();
    }

    @Test
    void invoiceOnlyRule_deliveryNoteApproveNeitherMovesStockNorCreatesWmsDraft() {
        Product p = persistProduct("WMSFIX-RULE-INV", new BigDecimal("30"));
        Warehouse w = persistWarehouse(false, true);
        w.setOutboundTriggerType(com.serp.domain.wms.WmsTriggerType.INVOICE);
        warehouseRepository.save(w);
        Customer customer = persistCustomer("WMSFIX-RULE-INV");

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("WMSFIX-KURAL-DN-" + (seq++));
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(customer.getId());
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("8"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);
        DeliveryNote saved = deliveryNoteService.create(dn);

        deliveryNoteService.submitForApproval(saved.getId());
        deliveryNoteService.approve(saved.getId());

        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("30");
        assertThat(documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId(
                DocumentChainService.DELIVERY_NOTE, saved.getId())).isEmpty();
    }

    @Test
    void purchaseDeliveryNote_buyerPartialResponseRemovesRejectedQuantity_andCannotBeSentToGib() {
        Product p = persistProduct("WMSFIX-BUYER", BigDecimal.ZERO);
        Warehouse w = persistWarehouse(false, false);
        Supplier supplier = persistSupplier("WMSFIX-BUYER");

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.PURCHASE);
        dn.setDeliveryNoteNumber("WMSFIX-ALIS-DN-" + (seq++));
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(supplier.getId());
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(p.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);
        DeliveryNote saved = deliveryNoteService.create(dn);
        deliveryNoteService.submitForApproval(saved.getId());
        deliveryNoteService.approve(saved.getId());
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("10");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> deliveryNoteService.sendToGib(saved.getId()))
                .hasMessageContaining("GİB");

        Long itemId = deliveryNoteRepository.findById(saved.getId()).orElseThrow().getItems().get(0).getId();
        DeliveryNote answered = deliveryNoteService.respondToReceipt(saved.getId(), "PARTIAL", java.util.Map.of(itemId, new BigDecimal("6")));

        assertThat(answered.getState()).isEqualTo(com.serp.domain.deliverynote.DeliveryNoteState.KISMI_ONAYLANDI);
        assertThat(answered.getItems().get(0).getRejectedQuantity()).isEqualByComparingTo("4");
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("6");
    }

    private Warehouse persistWarehouse(boolean hasInboundStaging, boolean hasOutboundStaging) {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("WMSFIX Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse.setHasInboundStaging(hasInboundStaging);
        warehouse.setHasOutboundStaging(hasOutboundStaging);
        return warehouseRepository.save(warehouse);
    }

    private Supplier persistSupplier(String code) {
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode(code + "-" + (seq++));
        supplier.setCompanyName("Test Tedarikçi " + code);
        return supplierRepository.save(supplier);
    }

    private Customer persistCustomer(String code) {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode(code + "-" + (seq++));
        customer.setCompanyName("Test Müşteri " + code);
        return customerRepository.save(customer);
    }
}
