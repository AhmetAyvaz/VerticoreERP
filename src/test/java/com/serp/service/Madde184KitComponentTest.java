package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.SystemParameterRepository;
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
 * bkz. PROGRESS madde 184 - canlı bulgu (bug-hunting fork'u, 14. tur): kit/BOM (set/paket ürün)
 * bileşen düşürme mantığı yalnızca {@link SalesInvoiceService}'de vardı, lot/seri deftrei
 * senkron değildi ve BLOCK politikasında kit'in kendi (her zaman 0 olan) stok alanı okunduğundan
 * hiçbir kit satılamıyordu. Ortak {@link KitComponentService} artık üç serviste de (Sales
 * Invoice, Delivery Note, Stock Voucher) AYNI şekilde bileşen bazında stok/lot/seri düşümü yapar.
 */
@SpringBootTest
@Transactional
class Madde184KitComponentTest {

    private static final Long COMPANY = 1L;

    @Autowired KitComponentService kitComponentService;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired ProductRepository productRepository;
    @Autowired ProductKitComponentRepository productKitComponentRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired StockLotRepository stockLotRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired ObjectMapper objectMapper;

    private long seq = System.nanoTime() % 100000;

    @Test
    void salesInvoiceKit_withLotComponent_keepsStockLotsSynced() throws Exception {
        Product component = persistProduct("LOT_EXPIRY", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("2"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(component.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo("R184-LOT1");
        lot.setExpiryDate(LocalDate.now().plusDays(30));
        lot.setQtyOnHand(new BigDecimal("10"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);

        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, null);
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("8"); // 10 - (2 bileşen/kit x 1 kit)
        assertThat(stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId())
                .get(0).getQtyOnHand()).isEqualByComparingTo("8"); // BUG fixed: eskiden 10'da kalırdı
    }

    @Test
    void salesInvoiceKit_withSerialComponent_missingSelection_isRejected() throws Exception {
        Product component = persistProduct("SERIAL", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, BigDecimal.ONE);
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();
        receiveSerial(component, w, "R184-SN-MISSING");

        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, null);
        Long invoiceId = invoiceRepository.save(invoice).getId();

        assertThatThrownBy(() -> salesInvoiceService.approve(invoiceId, 1L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Seri No secimi zorunludur");
    }

    @Test
    void salesInvoiceKit_withSerialComponent_correctSelection_consumesExactSerial() throws Exception {
        Product component = persistProduct("SERIAL", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, BigDecimal.ONE);
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();
        receiveSerial(component, w, "R184-SN-OLD");
        receiveSerial(component, w, "R184-SN-NEW");

        String json = objectMapper.writeValueAsString(List.of(selection(component.getId(), null, List.of("R184-SN-NEW"))));
        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, json);
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);

        var lots = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId());
        StockLot oldLot = lots.stream().filter(l -> "R184-SN-OLD".equals(l.getSerialNo())).findFirst().orElseThrow();
        StockLot newLot = lots.stream().filter(l -> "R184-SN-NEW".equals(l.getSerialNo())).findFirst().orElseThrow();
        assertThat(oldLot.getQtyOnHand()).isEqualByComparingTo("1"); // dokunulmadı
        assertThat(newLot.getQtyOnHand()).isEqualByComparingTo("0"); // istenen seri tüketildi
    }

    @Test
    void salesInvoiceKit_underBlockPolicy_componentSufficient_isAllowed() throws Exception {
        setParam("INV_ALLOW_NEGATIVE_STOCK", "BLOCK");
        Product component = persistProduct("NONE", false);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("2"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, null);
        Long invoiceId = invoiceRepository.save(invoice).getId();

        // BUG fixed: eskiden kit'in KENDİ (her zaman 0) stoğu okunup HER kit satışı reddedilirdi.
        salesInvoiceService.approve(invoiceId, 1L);

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("8");
    }

    @Test
    void salesInvoiceKit_underBlockPolicy_componentInsufficient_isRejected() throws Exception {
        setParam("INV_ALLOW_NEGATIVE_STOCK", "BLOCK");
        Product component = persistProduct("NONE", false);
        component.setCurrentStock(new BigDecimal("1")); // 2 gerekiyor, 1 var
        productRepository.save(component);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("2"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE, null);
        Long invoiceId = invoiceRepository.save(invoice).getId();

        assertThatThrownBy(() -> salesInvoiceService.approve(invoiceId, 1L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("kit bileseni");
    }

    @Test
    void deliveryNoteKit_salesDirection_expandsIntoComponents_notKitsOwnStock() {
        Product component = persistProduct("NONE", false);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("3"));
        Warehouse w = persistWarehouse();

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("M184-IRS-" + (seq++));
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(persistCustomer().getId());
        dn.setWarehouseId(w.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setActualShipDate(java.time.LocalDateTime.now());
        dn.setVehiclePlate("34ABC34");
        dn.setCarrierTaxNumber("1111111111");
        dn.setCreatedBy(1L);
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(kit.getId());
        item.setQuantity(BigDecimal.ONE);
        item.setDeliveryNote(dn);
        dn.getItems().add(item);

        DeliveryNote created = deliveryNoteService.create(dn);
        deliveryNoteService.submitForApproval(created.getId());
        deliveryNoteService.approve(created.getId());

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("7"); // 10 - 3
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0"); // kit'in kendi stoğu HİÇ hareket etmedi
    }

    @Test
    void stockVoucherKit_scrapOut_expandsIntoComponents() {
        Product component = persistProduct("NONE", false);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("4"));
        Warehouse w = persistWarehouse();

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(w.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(kit.getId());
        item.setQuantity(BigDecimal.ONE);
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("6"); // 10 - 4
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
        invoice.setInvoiceNumber("M184-" + (seq++));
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

    private Product persistProduct(String trackingType, boolean isKit) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M184-" + (seq++));
        product.setProductName(isKit ? "M184 Kit Ürün" : "M184 Bilesen Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setIsKit(isKit);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M184 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M184-CUS-" + (seq++));
        customer.setCompanyName("Test Müşteri M184");
        return customerRepository.save(customer);
    }

    private void setParam(String key, String value) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresent(sp -> {
            sp.setParamValue(value);
            systemParameterRepository.save(sp);
        });
    }
}
