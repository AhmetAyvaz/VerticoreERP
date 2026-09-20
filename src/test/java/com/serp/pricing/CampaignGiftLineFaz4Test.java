package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.SalesInvoiceService;
import com.serp.service.StockMovementService;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.pricing.CampaignService;
import com.serp.service.pricing.PricingEngine;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import com.serp.web.dto.pricing.PricingDtos.CalculateRequest;
import com.serp.web.dto.pricing.PricingDtos.CalculateResponse;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 143 FAZ 4 - hediye ürün (gift line) üretimi + 631/153 muhasebe. */
@SpringBootTest
@Transactional
class CampaignGiftLineFaz4Test {

    private static final Long COMPANY = 1L;

    @Autowired PricingEngine engine;
    @Autowired CampaignService campaignService;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired StockMovementService stockMovementService;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    private Product product(String salesPrice, String stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M143G-" + (seq++));
        p.setProductName("M143 FAZ4 Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(new BigDecimal(stock));
        return productRepository.save(p);
    }

    private CampaignDto giftCampaign(Long triggerProductId, Long giftProductId, String giftQty) {
        CampaignDto d = new CampaignDto();
        d.setCode("KMPG-" + (seq++));
        d.setName("Hediye Kampanyası");
        d.setCampaignType("PROMOTION");
        d.setStartDate(LocalDateTime.now().minusDays(1));
        d.setEndDate(LocalDateTime.now().plusDays(1));
        d.setPriority(1);
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetProductId(triggerProductId);
        d.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setGiftProductId(giftProductId);
        reward.setGiftQuantity(new BigDecimal(giftQty));
        d.setRewards(List.of(reward));
        return d;
    }

    private LineInput line(Long productId, String qty) {
        LineInput l = new LineInput();
        l.setLineRef("0");
        l.setProductId(productId);
        l.setQuantity(new BigDecimal(qty));
        l.setPriceType("SALES");
        return l;
    }

    @Test
    void giftCampaign_generatesSyntheticZeroPriceLine_whenStockSufficient() {
        Product trigger = product("1000.00", "0");
        Product gift = product("250.00", "50");
        campaignService.create(COMPANY, giftCampaign(trigger.getId(), gift.getId(), "1"));

        CalculateRequest req = new CalculateRequest();
        req.setLines(List.of(line(trigger.getId(), "1")));
        CalculateResponse resp = engine.calculateBatch(COMPANY, req);

        assertThat(resp.getLines()).hasSize(2);
        LineResult giftLine = resp.getLines().stream().filter(r -> Boolean.TRUE.equals(r.getIsPromotionalGift())).findFirst().orElseThrow();
        assertThat(giftLine.getProductId()).isEqualTo(gift.getId());
        assertThat(giftLine.getNetUnitPrice()).isEqualByComparingTo("0");
        assertThat(giftLine.getGiftStockShort()).isNotEqualTo(Boolean.TRUE);
        assertThat(giftLine.getBadges()).anyMatch(b -> b.getText().contains("HEDİYE"));
    }

    @Test
    void giftCampaign_flagsStockShort_whenGiftProductOutOfStock() {
        Product trigger = product("1000.00", "0");
        Product gift = product("250.00", "0"); // stok yok
        campaignService.create(COMPANY, giftCampaign(trigger.getId(), gift.getId(), "3"));

        CalculateRequest req = new CalculateRequest();
        req.setLines(List.of(line(trigger.getId(), "1")));
        CalculateResponse resp = engine.calculateBatch(COMPANY, req);

        LineResult giftLine = resp.getLines().stream().filter(r -> Boolean.TRUE.equals(r.getIsPromotionalGift())).findFirst().orElseThrow();
        assertThat(giftLine.getGiftStockShort()).isTrue();
    }

    @Test
    void promotionalGift_postsCostTo631_notMixedIntoCogs() {
        when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));

        User approver = new User();
        approver.setCompanyId(COMPANY);
        approver.setUsername("f4.approver-" + (seq++));
        approver.setFullName("F4 Approver");
        approver.setRole(UserRole.MUHASEBECI);
        approver = userRepository.save(approver);

        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("F4-" + (seq++));
        customer.setCompanyName("F4 Müşteri");
        customer = customerRepository.save(customer);

        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("F4 Depo");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);

        Product sold = product("1000.00", "0");
        Product gift = product("250.00", "0");
        // maliyet katmanları: satılan ürün 400, hediye ürün 60
        stockMovementService.recordIn(COMPANY, sold.getId(), warehouse.getId(), StockMovementType.ACILIS, 1L, new BigDecimal("10"), new BigDecimal("400"));
        stockMovementService.recordIn(COMPANY, gift.getId(), warehouse.getId(), StockMovementType.ACILIS, 1L, new BigDecimal("10"), new BigDecimal("60"));

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("F4-FAT-" + (seq++));
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        invoice.setNetTotal(new BigDecimal("1000.00"));
        invoice.setVatTotal(new BigDecimal("200.00"));
        invoice.setGrandTotal(new BigDecimal("1200.00"));

        InvoiceItem sale = new InvoiceItem();
        sale.setProductId(sold.getId());
        sale.setQuantity(new BigDecimal("1"));
        sale.setUnitPrice(new BigDecimal("1000"));
        sale.setVatRate(new BigDecimal("20"));
        sale.setLineTotal(new BigDecimal("1200.00"));
        sale.setInvoice(invoice);
        invoice.getItems().add(sale);

        InvoiceItem giftItem = new InvoiceItem();
        giftItem.setProductId(gift.getId());
        giftItem.setQuantity(new BigDecimal("2"));
        giftItem.setUnitPrice(BigDecimal.ZERO);
        giftItem.setVatRate(new BigDecimal("20"));
        giftItem.setLineTotal(BigDecimal.ZERO);
        giftItem.setIsPromotionalGift(true);
        giftItem.setInvoice(invoice);
        invoice.getItems().add(giftItem);

        Invoice saved = invoiceRepository.save(invoice);
        salesInvoiceService.approve(saved.getId(), approver.getId());
        salesInvoiceService.sendToGib(saved.getId(), approver.getId());
        salesInvoiceService.confirmEfatura(saved.getId(), approver.getId());

        var entries = journalEntryRepository.findAll().stream()
                .filter(e -> saved.getId().equals(e.getSourceDocumentId()))
                .toList();
        var allLines = entries.stream().flatMap(e -> e.getLines().stream()).toList();

        // 631.01 borç = hediye maliyeti 2 × 60 = 120; 153.01 alacak eşleşir.
        assertThat(allLines).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo("631.01");
            assertThat(l.getDebit()).isEqualByComparingTo("120.00");
        });
        // bkz. test.md SAT-03 (madde 242 FAZ 5) - 621 artık KDV oranına bölünüyor (V213);
        // satılan ürün %20 KDV'li → 621.01 fallback DEĞİL, 621.20.
        // 621.20 (STMM) borç = yalnız satılan ürün 1 × 400 = 400 (hediye maliyeti KARIŞMAZ).
        assertThat(allLines).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo("621.20");
            assertThat(l.getDebit()).isEqualByComparingTo("400.00");
        });
    }
}
