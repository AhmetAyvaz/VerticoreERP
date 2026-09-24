package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.PosReceipt;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptItemRequestDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 193 - canlı bulgu (bug-hunting fork'u, 22. tur): {@code PosReceiptItem} ve
 * {@code CreditNoteItem} (kit-dışı dal) satırlarında lot/seri no tutacak HİÇ alan yoktu -
 * {@code StockLotService} bu iki servise hiç enjekte edilmemişti, lot/seri takipli üründe
 * {@code stock_lots} kalıcı olarak senkron dışı kalıyordu. Kullanıcı onayıyla ("Tam mimari"), kit
 * ürünlerde madde 184/185'te kurulan mimari (migration + DTO + servis + frontend) burada da
 * kuruldu.
 */
@SpringBootTest
@Transactional
class Madde193PosAndReturnLotSerialTest {

    private static final Long COMPANY = 1L;

    @Autowired PosReceiptService posReceiptService;
    @Autowired ReturnService returnService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired CreditNoteRepository creditNoteRepository;
    @Autowired StockLotRepository stockLotRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    private void enablePos() {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, "POS_ENABLED").ifPresent(sp -> {
            sp.setParamValue("true");
            systemParameterRepository.save(sp);
        });
    }

    @Test
    void posSale_withLotItem_consumesFefoAndCancelRestoresIt() {
        enablePos();
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        openingLot(product, warehouse, "M193-POS-LOT1", "10");
        Customer customer = persistCustomer();

        PosReceiptCreateRequestDto request = new PosReceiptCreateRequestDto();
        request.setWarehouseId(warehouse.getId());
        request.setCustomerId(customer.getId());
        request.setPaymentType("NAKIT");
        PosReceiptItemRequestDto item = new PosReceiptItemRequestDto();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("3"));
        item.setUnitPrice(new BigDecimal("50"));
        item.setVatRate(new BigDecimal("20"));
        request.setItems(List.of(item));

        PosReceipt receipt = posReceiptService.create(COMPANY, 1L, request);

        // BUG fixed: eskiden stock_lots'a hiç dokunulmuyordu (satır hiç lot alanı taşımıyordu).
        assertThat(lotQty(product.getId(), "M193-POS-LOT1")).isEqualByComparingTo("7"); // 10 - 3

        posReceiptService.cancel(COMPANY, receipt.getId());

        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(product.getId(), "M193-POS-LOT1")).isEqualByComparingTo("10");
    }

    @Test
    void posSale_withSerialItem_consumesExactUnitAndCancelReactivatesIt() {
        enablePos();
        Product product = persistProduct("SERIAL");
        Warehouse warehouse = persistWarehouse();
        receiveSerial(product, warehouse, "M193-POS-SN1");
        Customer customer = persistCustomer();

        PosReceiptCreateRequestDto request = new PosReceiptCreateRequestDto();
        request.setWarehouseId(warehouse.getId());
        request.setCustomerId(customer.getId());
        request.setPaymentType("NAKIT");
        PosReceiptItemRequestDto item = new PosReceiptItemRequestDto();
        item.setProductId(product.getId());
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(new BigDecimal("500"));
        item.setVatRate(new BigDecimal("20"));
        item.setSerialNumbers(List.of("M193-POS-SN1"));
        request.setItems(List.of(item));

        PosReceipt receipt = posReceiptService.create(COMPANY, 1L, request);

        var depleted = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, product.getId())
                .stream().filter(l -> "M193-POS-SN1".equals(l.getSerialNo())).findFirst().orElseThrow();
        assertThat(depleted.getQtyOnHand()).isEqualByComparingTo("0");

        posReceiptService.cancel(COMPANY, receipt.getId());

        var restored = stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, product.getId())
                .stream().filter(l -> "M193-POS-SN1".equals(l.getSerialNo())).findFirst().orElseThrow();
        assertThat(restored.getQtyOnHand()).isEqualByComparingTo("1");
        assertThat(restored.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void salesReturn_withPlainLotItem_restoresStockLots() {
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        openingLot(product, warehouse, "M193-RET-LOT1", "10");
        Customer customer = persistCustomer();

        // ürün satıldı varsayımıyla (iade akışı orijinal faturaya bakmadan da approve edilebilir -
        // bkz. Madde185 testinin AYNI deseni) doğrudan bileşen stoğu düşürülmüş gibi kurgulanır.
        product.setCurrentStock(new BigDecimal("7"));
        productRepository.save(product);
        stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, product.getId()).get(0)
                .setQtyOnHand(new BigDecimal("7"));

        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.SALES);
        cn.setCreditNoteNumber("M193-IADE-" + (seq++));
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(customer.getId());
        cn.setWarehouseId(warehouse.getId());
        cn.setCreditNoteDate(LocalDate.now());
        cn.setNetTotal(new BigDecimal("150"));
        cn.setVatTotal(new BigDecimal("30"));
        cn.setGrandTotal(new BigDecimal("180"));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("3"));
        item.setUnitPrice(new BigDecimal("50"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("180"));
        item.setLotNo("M193-RET-LOT1");
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote saved = creditNoteRepository.save(cn);

        returnService.approve(saved.getId(), 1L);

        // BUG fixed: eskiden CreditNoteItem'da bu alan hiç yoktu, stock_lots hiç güncellenmiyordu.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
        assertThat(lotQty(product.getId(), "M193-RET-LOT1")).isEqualByComparingTo("10");
    }

    @Test
    void purchaseReturn_withPlainLotItem_drawsStockLotsBackDown() {
        Product product = persistProduct("LOT");
        Warehouse warehouse = persistWarehouse();
        openingLot(product, warehouse, "M193-PRET-LOT1", "10");
        Supplier supplier = persistSupplier();

        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.PURCHASE);
        cn.setCreditNoteNumber("M193-PIADE-" + (seq++));
        cn.setPartyType(PartyType.SUPPLIER);
        cn.setPartyId(supplier.getId());
        cn.setWarehouseId(warehouse.getId());
        cn.setCreditNoteDate(LocalDate.now());
        cn.setNetTotal(new BigDecimal("100"));
        cn.setVatTotal(new BigDecimal("20"));
        cn.setGrandTotal(new BigDecimal("120"));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("4"));
        item.setUnitPrice(new BigDecimal("25"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("120"));
        item.setLotNo("M193-PRET-LOT1");
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote saved = creditNoteRepository.save(cn);

        returnService.approve(saved.getId(), 1L);

        // BUG fixed: tedarikçiye geri gönderilen parti artık stock_lots'tan da düşülüyor.
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("6"); // 10 - 4
        assertThat(lotQty(product.getId(), "M193-PRET-LOT1")).isEqualByComparingTo("6");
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

    private void receiveSerial(Product product, Warehouse warehouse, String serial) {
        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(product.getId());
        lot.setWarehouseId(warehouse.getId());
        lot.setSerialNo(serial);
        lot.setQtyOnHand(BigDecimal.ONE);
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        product.setCurrentStock(BigDecimal.ONE);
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
        product.setStockCode("M193-" + (seq++));
        product.setProductName("M193 Test Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M193 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M193-CUS-" + (seq++));
        customer.setCompanyName("M193 Test Müşteri");
        customer.setBalance(BigDecimal.ZERO);
        return customerRepository.save(customer);
    }

    private Supplier persistSupplier() {
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode("M193-SUP-" + (seq++));
        supplier.setCompanyName("M193 Test Tedarikçi");
        return supplierRepository.save(supplier);
    }
}
