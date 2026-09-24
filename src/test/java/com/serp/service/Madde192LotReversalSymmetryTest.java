package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.wms.WmsInboundService;
import com.serp.service.wms.WmsOutboundService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 192 - canlı bulgu (bug-hunting fork'u, 22. tur + kod incelemesi sırasında
 * bulunan ek bulgu): madde 185-190'ın tekrar tekrar kapattığı AYNI hata sınıfı - bir belgenin
 * ONAY/UYGULAMA anında lot/seri takipli üründe {@code stockLotService.issue()/receive()}
 * çağrılırken, İPTAL/TERS-KAYIT anında bunun simetriği hiç çağrılmıyordu - BEŞ AYRI kod yolunda
 * daha: (1) {@code SalesInvoiceService#reverseBusinessEffects} kit-DIŞI dal (kod incelemesi
 * bulgusu - madde 186 yalnızca KIT dalını düzeltmişti), (2) {@code DeliveryNoteService#reverseStock}
 * kit-dışı SALES ve PURCHASE dalları (madde 187 yalnızca KIT dalını düzeltmişti), (3) {@code
 * StockVoucherService#reverseOut/reverseIn} TRANSFER-dışı fiş türleri (madde 188 yalnızca TRANSFER
 * dalını düzeltmişti), (4) {@code WmsInboundService#cancel}, (5) {@code WmsOutboundService#cancel}.
 */
@SpringBootTest
@Transactional
class Madde192LotReversalSymmetryTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired DeliveryNoteService deliveryNoteService;
    @Autowired StockVoucherService stockVoucherService;
    @Autowired WmsInboundService wmsInboundService;
    @Autowired WmsOutboundService wmsOutboundService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired StockLotRepository stockLotRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void cancellingSalesInvoice_withPlainLotItem_restoresStockLots() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        openingLot(product, warehouse, "M192-INV-LOT1", "10");
        Customer customer = persistCustomer();

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("M192-FAT-" + (seq++));
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        invoice.setNetTotal(new BigDecimal("200.00"));
        invoice.setVatTotal(new BigDecimal("40.00"));
        invoice.setGrandTotal(new BigDecimal("240.00"));
        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("4"));
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("240.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        Long invoiceId = invoiceRepository.save(invoice).getId();

        salesInvoiceService.approve(invoiceId, 1L);
        assertThat(lotQty(product.getId(), "M192-INV-LOT1")).isEqualByComparingTo("6"); // 10 - 4

        salesInvoiceService.cancelBeforeGibSend(invoiceId, 1L);

        // BUG fixed: current_stock her zaman doğru dönüyordu, stock_lots da artık geri yükleniyor.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(product.getId(), "M192-INV-LOT1")).isEqualByComparingTo("10");
    }

    @Test
    void cancellingSalesDeliveryNote_withPlainLotItem_restoresStockLots() {
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        openingLot(product, warehouse, "M192-DN-LOT1", "10");
        Customer customer = persistCustomer();

        DeliveryNote dn = salesDeliveryNote(warehouse, customer.getId());
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("3"));
        item.setDeliveryNote(dn);
        dn.getItems().add(item);

        DeliveryNote created = deliveryNoteService.create(dn);
        deliveryNoteService.submitForApproval(created.getId());
        deliveryNoteService.approve(created.getId());
        assertThat(lotQty(product.getId(), "M192-DN-LOT1")).isEqualByComparingTo("7"); // 10 - 3

        deliveryNoteService.cancel(created.getId());

        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(product.getId(), "M192-DN-LOT1")).isEqualByComparingTo("10");
    }

    @Test
    void cancellingPurchaseDeliveryNote_withPlainLotItem_drawsStockLotsBackDown() {
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        Supplier supplier = persistSupplier();

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.PURCHASE);
        dn.setDeliveryNoteNumber("M192-PIRS-" + (seq++));
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(supplier.getId());
        dn.setWarehouseId(warehouse.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setActualShipDate(LocalDateTime.now());
        dn.setVehiclePlate("34XYZ34");
        dn.setCarrierTaxNumber("2222222222");
        dn.setCreatedBy(1L);
        DeliveryNoteItem item = new DeliveryNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setLotNo("M192-PDN-LOT1");
        item.setDeliveryNote(dn);
        dn.getItems().add(item);

        DeliveryNote created = deliveryNoteService.create(dn);
        deliveryNoteService.submitForApproval(created.getId());
        deliveryNoteService.approve(created.getId());
        assertThat(lotQty(product.getId(), "M192-PDN-LOT1")).isEqualByComparingTo("5");

        deliveryNoteService.cancel(created.getId());

        // BUG fixed: PURCHASE yönünde de simetrik issue() ile alınan parti geri düşülür.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        assertThat(lotQty(product.getId(), "M192-PDN-LOT1")).isEqualByComparingTo("0");
    }

    @Test
    void cancellingScrapVoucher_withPlainLotItem_restoresStockLots() {
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        openingLot(product, warehouse, "M192-SCRAP-LOT1", "10");

        StockVoucher draft = new StockVoucher();
        draft.setVoucherType(StockVoucherType.SCRAP);
        draft.setDirection("OUT");
        draft.setWarehouseId(warehouse.getId());
        draft.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("4"));
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, draft, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);
        assertThat(lotQty(product.getId(), "M192-SCRAP-LOT1")).isEqualByComparingTo("6"); // 10 - 4

        stockVoucherService.cancel(COMPANY, saved.getId(), 1L);

        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(product.getId(), "M192-SCRAP-LOT1")).isEqualByComparingTo("10");
    }

    @Test
    void cancellingCompletedWmsInbound_withLotItem_issuesBackOutOfStockLots() {
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();

        WmsInboundHeader h = new WmsInboundHeader();
        h.setWarehouseId(warehouse.getId());
        WmsInboundItem it = new WmsInboundItem();
        it.setProductId(product.getId());
        it.setExpectedQty(new BigDecimal("8"));
        WmsInboundHeader created = wmsInboundService.create(COMPANY, 1L, h, List.of(it), null, null);
        Long itemId = created.getItems().get(0).getId();
        wmsInboundService.setAcceptedQuantity(COMPANY, created.getId(), itemId, new BigDecimal("8"),
                "M192-WMSIN-LOT1", null, null, null, null);
        wmsInboundService.complete(COMPANY, created.getId());
        assertThat(lotQty(product.getId(), "M192-WMSIN-LOT1")).isEqualByComparingTo("8");

        wmsInboundService.cancel(COMPANY, created.getId());

        // BUG fixed: complete()'in receive()'ıyla SİMETRİK issue() artık çağrılıyor - hayalet
        // fazla stok_lots kalmıyor.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        assertThat(lotQty(product.getId(), "M192-WMSIN-LOT1")).isEqualByComparingTo("0");
    }

    @Test
    void cancellingDispatchedWmsOutbound_withLotItem_receivesBackIntoStockLots() {
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        openingLot(product, warehouse, "M192-WMSOUT-LOT1", "6");

        WmsOutboundHeader h = new WmsOutboundHeader();
        h.setWarehouseId(warehouse.getId());
        WmsOutboundItem it = new WmsOutboundItem();
        it.setProductId(product.getId());
        it.setExpectedQty(new BigDecimal("6"));
        WmsOutboundHeader created = wmsOutboundService.create(COMPANY, 1L, h, List.of(it), null, null);
        wmsOutboundService.dispatch(COMPANY, created.getId(), null, "34DEF34");
        assertThat(lotQty(product.getId(), "M192-WMSOUT-LOT1")).isEqualByComparingTo("0");

        wmsOutboundService.cancel(COMPANY, created.getId());

        // BUG fixed: dispatch()'in issue()'ıyla SİMETRİK receive() artık çağrılıyor.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("6");
        assertThat(lotQty(product.getId(), "M192-WMSOUT-LOT1")).isEqualByComparingTo("6");
    }

    private DeliveryNote salesDeliveryNote(Warehouse warehouse, Long customerId) {
        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.SALES);
        dn.setDeliveryNoteNumber("M192-IRS-" + (seq++));
        dn.setPartyType(PartyType.CUSTOMER);
        dn.setPartyId(customerId);
        dn.setWarehouseId(warehouse.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setActualShipDate(LocalDateTime.now());
        dn.setVehiclePlate("34ABC34");
        dn.setCarrierTaxNumber("1111111111");
        dn.setCreatedBy(1L);
        return dn;
    }

    private void openingLot(Product product, Warehouse warehouse, String lotNo, String qty) {
        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(product.getId());
        lot.setWarehouseId(warehouse.getId());
        lot.setLotNo(lotNo);
        lot.setQtyOnHand(new BigDecimal(qty));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        product.setCurrentStock(new BigDecimal(qty));
        productRepository.save(product);
    }

    private BigDecimal lotQty(Long productId, String lotNo) {
        return stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, productId).stream()
                .filter(l -> lotNo.equals(l.getLotNo()))
                .findFirst()
                .map(StockLot::getQtyOnHand)
                .orElse(BigDecimal.ZERO);
    }

    private Product persistProduct(String trackingType) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M192-" + (seq++));
        product.setProductName("M192 Test Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setPurchasePrice(BigDecimal.TEN);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M192 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M192-CUS-" + (seq++));
        customer.setCompanyName("M192 Test Müşteri");
        customer.setBalance(BigDecimal.ZERO);
        return customerRepository.save(customer);
    }

    private Supplier persistSupplier() {
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode("M192-SUP-" + (seq++));
        supplier.setCompanyName("M192 Test Tedarikçi");
        return supplierRepository.save(supplier);
    }
}
