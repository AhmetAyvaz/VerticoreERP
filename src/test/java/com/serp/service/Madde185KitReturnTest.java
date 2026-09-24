package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.ComponentSerialSelectionDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 185 - canlı bulgu (bug-hunting fork'u, 15. tur): satılan bir kit iade
 * edildiğinde {@link ReturnService#approve} kit'in KENDİ (her zaman 0 olması gereken) stok
 * alanına doğrudan giriş yazıyordu VE bileşenler asla geri yüklenmiyordu (madde 184'ün
 * consumeOutbound'unun simetriği - {@code KitComponentService#restoreInbound} - hiç yoktu).
 */
@SpringBootTest
@Transactional
class Madde185KitReturnTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired ReturnService returnService;
    @Autowired ProductRepository productRepository;
    @Autowired ProductKitComponentRepository productKitComponentRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired CreditNoteRepository creditNoteRepository;
    @Autowired StockLotRepository stockLotRepository;
    @Autowired ObjectMapper objectMapper;

    private long seq = System.nanoTime() % 100000;

    @Test
    void kitReturn_withLotComponent_restoresComponentNotKitItself() throws Exception {
        Product component = persistProduct("LOT", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("2"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(component.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo("M185-LOT1");
        lot.setQtyOnHand(new BigDecimal("10"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);

        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, null);
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("8"); // 10 - 2
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");

        String json = objectMapper.writeValueAsString(List.of(selection(component.getId(), "M185-LOT1", null)));
        CreditNote cn = kitReturn(c, w, kit, invoiceId, BigDecimal.ONE, json);
        CreditNote saved = creditNoteRepository.save(cn);
        returnService.approve(saved.getId(), 1L);

        // BUG fixed: kit'in KENDİ stoğu 0'da kalmalı, bileşen geri yüklenmeli.
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10"); // 8 + 2 geri
        assertThat(stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId())
                .get(0).getQtyOnHand()).isEqualByComparingTo("10");
    }

    @Test
    void kitReturn_withoutLotSelection_isRejected() {
        Product component = persistProduct("LOT", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, BigDecimal.ONE);
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();
        component.setCurrentStock(new BigDecimal("5"));
        productRepository.save(component);
        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(component.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo("M185-LOT2");
        lot.setQtyOnHand(new BigDecimal("5"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);

        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, null);
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);

        CreditNote cn = kitReturn(c, w, kit, invoiceId, BigDecimal.ONE, null);
        CreditNote saved = creditNoteRepository.save(cn);

        assertThatThrownBy(() -> returnService.approve(saved.getId(), 1L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lot/Parti No secimi zorunludur");
    }

    @Test
    void kitReturn_withSerialComponent_unknownSerial_isRejected() throws Exception {
        Product component = persistProduct("SERIAL", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, BigDecimal.ONE);
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();
        receiveSerial(component, w, "M185-SN-REAL");

        String saleJson = objectMapper.writeValueAsString(List.of(selection(component.getId(), null, List.of("M185-SN-REAL"))));
        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, saleJson);
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L); // consumes M185-SN-REAL

        String json = objectMapper.writeValueAsString(List.of(selection(component.getId(), null, List.of("M185-SN-FAKE"))));
        CreditNote cn = kitReturn(c, w, kit, invoiceId, BigDecimal.ONE, json);
        CreditNote saved = creditNoteRepository.save(cn);

        assertThatThrownBy(() -> returnService.approve(saved.getId(), 1L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("tuketilmemis");
    }

    @Test
    void kitReturn_withSerialComponent_correctSerial_restoresExactUnit() throws Exception {
        Product component = persistProduct("SERIAL", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, BigDecimal.ONE);
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();
        receiveSerial(component, w, "M185-SN-1");

        String saleJson = objectMapper.writeValueAsString(List.of(selection(component.getId(), null, List.of("M185-SN-1"))));
        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, saleJson);
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);

        var depleted = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId())
                .stream().filter(l -> "M185-SN-1".equals(l.getSerialNo())).findFirst().orElseThrow();
        assertThat(depleted.getQtyOnHand()).isEqualByComparingTo("0");

        String json = objectMapper.writeValueAsString(List.of(selection(component.getId(), null, List.of("M185-SN-1"))));
        CreditNote cn = kitReturn(c, w, kit, invoiceId, BigDecimal.ONE, json);
        CreditNote saved = creditNoteRepository.save(cn);
        returnService.approve(saved.getId(), 1L);

        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        var restored = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId())
                .stream().filter(l -> "M185-SN-1".equals(l.getSerialNo())).findFirst().orElseThrow();
        assertThat(restored.getQtyOnHand()).isEqualByComparingTo("1");
        assertThat(restored.getStatus()).isEqualTo("ACTIVE");
    }

    private ComponentSerialSelectionDto selection(Long componentProductId, String lotNo, List<String> serials) {
        ComponentSerialSelectionDto dto = new ComponentSerialSelectionDto();
        dto.setComponentProductId(componentProductId);
        dto.setLotNo(lotNo);
        dto.setSerialNumbers(serials);
        return dto;
    }

    private void linkComponent(Product kit, Product component, BigDecimal qty) {
        ProductKitComponent comp = new ProductKitComponent();
        comp.setCompanyId(COMPANY);
        comp.setKitProductId(kit.getId());
        comp.setComponentProductId(component.getId());
        comp.setQuantity(qty);
        productKitComponentRepository.save(comp);
    }

    private void receiveSerial(Product product, Warehouse w, String serial) {
        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(product.getId());
        lot.setWarehouseId(w.getId());
        lot.setSerialNo(serial);
        lot.setQtyOnHand(BigDecimal.ONE);
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        product.setCurrentStock((product.getCurrentStock() == null ? BigDecimal.ZERO : product.getCurrentStock()).add(BigDecimal.ONE));
        productRepository.save(product);
    }

    private Invoice kitInvoice(Customer c, Warehouse w, Product kit, BigDecimal qty, String componentSelectionsJson) {
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("M185-" + (seq++));
        invoice.setCustomerId(c.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        BigDecimal net = qty.multiply(new BigDecimal("100"));
        BigDecimal vat = net.multiply(new BigDecimal("0.20"));
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        InvoiceItem item = new InvoiceItem();
        item.setProductId(kit.getId());
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.add(vat));
        item.setComponentSerialSelectionsJson(componentSelectionsJson);
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        return invoice;
    }

    private CreditNote kitReturn(Customer c, Warehouse w, Product kit, Long originalInvoiceId, BigDecimal qty,
            String componentSelectionsJson) {
        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.SALES);
        cn.setOriginalInvoiceId(originalInvoiceId);
        cn.setCreditNoteNumber("M185-IADE-" + (seq++));
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(c.getId());
        cn.setWarehouseId(w.getId());
        cn.setCreditNoteDate(LocalDate.now());
        BigDecimal net = qty.multiply(new BigDecimal("100"));
        cn.setNetTotal(net);
        cn.setVatTotal(net.multiply(new BigDecimal("0.20")));
        cn.setGrandTotal(net.multiply(new BigDecimal("1.20")));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(kit.getId());
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.multiply(new BigDecimal("1.20")));
        item.setComponentSerialSelectionsJson(componentSelectionsJson);
        item.setCreditNote(cn);
        cn.getItems().add(item);
        return cn;
    }

    private Product persistProduct(String trackingType, boolean isKit) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M185-" + (seq++));
        product.setProductName(isKit ? "M185 Kit Ürün" : "M185 Bilesen Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setIsKit(isKit);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M185 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M185-CUS-" + (seq++));
        customer.setCompanyName("Test Müşteri M185");
        return customerRepository.save(customer);
    }
}
