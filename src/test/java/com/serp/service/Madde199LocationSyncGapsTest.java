package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.StockTransfer;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.PosReceipt;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockByLocationRepository;
import com.serp.repository.StockTransferRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptItemRequestDto;
import com.serp.web.dto.StockTransferDto;
import com.serp.web.dto.StockTransferItemDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 199 - canlı bulgu (bug-hunting fork'u, 28. tur): madde 171'in kurduğu
 * "her stok hareketinin yanında {@code stock_by_location} de güncellenir" deseni iki serviste
 * hiç uygulanmamıştı: (deprecated ama canlı erişilebilir) {@code StockTransferService} ve
 * {@code PosReceiptService} - company-geneli toplam ({@code current_stock}) doğru kalırken
 * lokasyon takipli bir depoda GENEL lokasyon bakiyesi kalıcı olarak senkron dışı kalıyordu.
 */
@SpringBootTest
@Transactional
class Madde199LocationSyncGapsTest {

    private static final Long COMPANY = 1L;

    @Autowired StockTransferService stockTransferService;
    @Autowired PosReceiptService posReceiptService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseLocationRepository warehouseLocationRepository;
    @Autowired StockByLocationRepository stockByLocationRepository;
    @Autowired StockTransferRepository stockTransferRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    private void enablePos() {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, "POS_ENABLED").ifPresent(sp -> {
            sp.setParamValue("true");
            systemParameterRepository.save(sp);
        });
    }

    private BigDecimal genelLocBalance(Long warehouseId, Long productId) {
        Long locId = warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(COMPANY, warehouseId, "GENEL")
                .map(l -> l.getId()).orElse(null);
        if (locId == null) {
            return BigDecimal.ZERO;
        }
        return stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, locId, productId)
                .map(StockByLocation::getQuantity).orElse(BigDecimal.ZERO);
    }

    @Test
    void stockTransfer_betweenLocationRequiredWarehouses_syncsGenelLocationBothWays() {
        Product product = persistProduct("30");
        Warehouse source = persistLocationWarehouse();
        Warehouse target = persistLocationWarehouse();
        // Kaynak depoda GENEL lokasyona başlangıç bakiyesi ver (normal akışta buraya zaten
        // ürün girer - burada doğrudan simüle ediyoruz).
        seedGenelLocation(source.getId(), product.getId(), "30");

        StockTransferDto req = new StockTransferDto();
        req.setSourceWarehouseId(source.getId());
        req.setTargetWarehouseId(target.getId());
        StockTransferItemDto item = new StockTransferItemDto();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("8"));
        req.setItems(List.of(item));

        StockTransfer created = stockTransferService.create(COMPANY, 1L, req);

        // BUG fixed: eskiden GENEL lokasyon hiç değişmezdi (kaynak 30'da kalır, hedefte hiç
        // satır oluşmazdı) - artık company-geneli toplamla TUTARLI.
        assertThat(genelLocBalance(source.getId(), product.getId())).isEqualByComparingTo("22");
        assertThat(genelLocBalance(target.getId(), product.getId())).isEqualByComparingTo("8");

        stockTransferService.cancel(COMPANY, created.getId());

        assertThat(genelLocBalance(source.getId(), product.getId())).isEqualByComparingTo("30");
        assertThat(genelLocBalance(target.getId(), product.getId())).isEqualByComparingTo("0");
    }

    @Test
    void posReceipt_onLocationRequiredWarehouse_syncsGenelLocation() {
        enablePos();
        Product product = persistProduct("20");
        Warehouse warehouse = persistLocationWarehouse();
        seedGenelLocation(warehouse.getId(), product.getId(), "20");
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

        // BUG fixed: eskiden GENEL lokasyon hiç düşmezdi.
        assertThat(genelLocBalance(warehouse.getId(), product.getId())).isEqualByComparingTo("17");

        posReceiptService.cancel(COMPANY, receipt.getId());

        assertThat(genelLocBalance(warehouse.getId(), product.getId())).isEqualByComparingTo("20");
    }

    private void seedGenelLocation(Long warehouseId, Long productId, String qty) {
        com.serp.domain.inventory.WarehouseLocation loc = warehouseLocationRepository
                .findByCompanyIdAndWarehouseIdAndCode(COMPANY, warehouseId, "GENEL")
                .orElseGet(() -> {
                    com.serp.domain.inventory.WarehouseLocation l = new com.serp.domain.inventory.WarehouseLocation();
                    l.setCompanyId(COMPANY);
                    l.setWarehouseId(warehouseId);
                    l.setCode("GENEL");
                    l.setLocationType("GENERAL");
                    l.setIsPickable(false);
                    return warehouseLocationRepository.save(l);
                });
        StockByLocation bal = stockByLocationRepository.findByCompanyIdAndLocationIdAndProductId(COMPANY, loc.getId(), productId)
                .orElseGet(() -> {
                    StockByLocation b = new StockByLocation();
                    b.setCompanyId(COMPANY);
                    b.setLocationId(loc.getId());
                    b.setProductId(productId);
                    b.setQuantity(BigDecimal.ZERO);
                    return b;
                });
        bal.setQuantity(new BigDecimal(qty));
        stockByLocationRepository.save(bal);
    }

    private Product persistProduct(String stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M199-" + (seq++));
        p.setProductName("M199 Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal(stock));
        p.setPurchasePrice(new BigDecimal("10"));
        return productRepository.save(p);
    }

    private Warehouse persistLocationWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M199 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsLocationRequired(true);
        return warehouseRepository.save(w);
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M199-CUS-" + (seq++));
        c.setCompanyName("M199 Test Musteri");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.save(c);
    }
}
