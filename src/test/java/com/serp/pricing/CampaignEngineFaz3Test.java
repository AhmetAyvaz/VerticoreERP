package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.pricing.Campaign;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CampaignRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.SalesInvoiceService;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.pricing.CampaignEngine;
import com.serp.service.pricing.CampaignService;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 143 FAZ 3 - sepet (BASKET) kampanyası çözümlemesi, orantılı KDV dağıtımı,
 * kullanım limiti ve onay/iptal kullanım sayacı simetrisi. Gerçek PostgreSQL, {@code @Transactional}
 * rollback. */
@SpringBootTest
@Transactional
class CampaignEngineFaz3Test {

    private static final Long COMPANY = 1L;

    @Autowired CampaignEngine campaignEngine;
    @Autowired CampaignService campaignService;
    @Autowired CampaignRepository campaignRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    private CampaignDto basketCampaign(String rate, String amount, String minAmount, int priority) {
        CampaignDto d = new CampaignDto();
        d.setCode("KMPB-" + (seq++));
        d.setName("Sepet Test");
        d.setCampaignType("BASKET");
        d.setStartDate(LocalDateTime.now().minusDays(1));
        d.setEndDate(LocalDateTime.now().plusDays(1));
        d.setPriority(priority);
        d.setIsStackable(false);
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setMinAmount(new BigDecimal(minAmount));
        d.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        if (rate != null) reward.setDiscountRate(new BigDecimal(rate));
        if (amount != null) reward.setDiscountAmount(new BigDecimal(amount));
        d.setRewards(List.of(reward));
        return d;
    }

    private Map<BigDecimal, BigDecimal> buckets(Object... rateNetPairs) {
        LinkedHashMap<BigDecimal, BigDecimal> m = new LinkedHashMap<>();
        for (int i = 0; i < rateNetPairs.length; i += 2) {
            m.put(new BigDecimal(rateNetPairs[i].toString()), new BigDecimal(rateNetPairs[i + 1].toString()));
        }
        return m;
    }

    @Test
    void belowThreshold_noBasketCampaign() {
        campaignService.create(COMPANY, basketCampaign("10", null, "5000", 1));
        var result = campaignEngine.resolveBasketCampaign(COMPANY, null, buckets("20", "1000.00"));
        assertThat(result).isEmpty();
    }

    @Test
    void atThreshold_percentageBasketCampaign_applied() {
        var created = campaignService.create(COMPANY, basketCampaign("10", null, "1000", 1));
        var result = campaignEngine.resolveBasketCampaign(COMPANY, null, buckets("20", "1000.00"));
        assertThat(result).isPresent();
        assertThat(result.get().campaignId()).isEqualTo(created.getId());
        assertThat(result.get().totalDiscount()).isEqualByComparingTo("100.00"); // 1000 * %10
    }

    @Test
    void multiVatRate_discountSplitProportionallyByNetWeight() {
        campaignService.create(COMPANY, basketCampaign(null, "300", "1000", 1));
        // %10 grubu: 1000 matrah, %20 grubu: 2000 matrah -> toplam 3000; indirim 300 (10 TL sabit degil,
        // 300 TL sabit) -> %10 grubuna 100, %20 grubuna 200 pay.
        var result = campaignEngine.resolveBasketCampaign(COMPANY, null, buckets("10", "1000.00", "20", "2000.00"));
        assertThat(result).isPresent();
        Map<BigDecimal, BigDecimal> byRate = result.get().discountByVatRate();
        assertThat(byRate.get(new BigDecimal("10"))).isEqualByComparingTo("100.00");
        assertThat(byRate.get(new BigDecimal("20"))).isEqualByComparingTo("200.00");
        assertThat(byRate.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("300.00");
    }

    @Test
    void usageLimitExhausted_campaignSkipped() {
        var created = campaignService.create(COMPANY, basketCampaign("10", null, "1000", 1));
        Campaign c = campaignRepository.findById(created.getId()).orElseThrow();
        c.setMaxUsageLimit(1);
        c.setCurrentUsageCount(1);
        campaignRepository.save(c);
        var result = campaignEngine.resolveBasketCampaign(COMPANY, null, buckets("20", "5000.00"));
        assertThat(result).isEmpty();
    }

    @Test
    void higherPriorityBasketCampaignWins_whenNonStackable() {
        campaignService.create(COMPANY, basketCampaign("5", null, "1000", 5));
        var strong = campaignService.create(COMPANY, basketCampaign("20", null, "1000", 1));
        var result = campaignEngine.resolveBasketCampaign(COMPANY, null, buckets("20", "1000.00"));
        assertThat(result).isPresent();
        assertThat(result.get().campaignId()).isEqualTo(strong.getId());
        assertThat(result.get().totalDiscount()).isEqualByComparingTo("200.00");
    }

    @Test
    void usageCount_incrementsOnApproval_decrementsOnCancellation() {
        when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        var created = campaignService.create(COMPANY, basketCampaign("10", null, "100", 1));

        User approver = new User();
        approver.setCompanyId(COMPANY);
        approver.setUsername("f3.approver-" + (seq++));
        approver.setFullName("F3 Approver");
        approver.setRole(UserRole.MUHASEBECI);
        approver = userRepository.save(approver);

        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("F3-" + (seq++));
        customer.setCompanyName("F3 Musteri");
        customer = customerRepository.save(customer);

        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("F3-" + (seq++));
        product.setProductName("F3 Urun");
        product.setUnit("ADET");
        product.setSalesPrice(new BigDecimal("100"));
        product.setCurrentStock(new BigDecimal("100"));
        product = productRepository.save(product);

        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("F3 Depo");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("F3-FAT-" + (seq++));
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
        invoice.setBasketCampaignId(created.getId());
        invoice.setBasketCampaignDiscountAmount(new BigDecimal("100.00"));
        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("1200.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        Invoice saved = invoiceRepository.save(invoice);

        salesInvoiceService.approve(saved.getId(), approver.getId());
        assertThat(campaignRepository.findById(created.getId()).orElseThrow().getCurrentUsageCount()).isEqualTo(1);

        salesInvoiceService.sendToGib(saved.getId(), approver.getId());
        salesInvoiceService.confirmEfatura(saved.getId(), approver.getId());
        salesInvoiceService.cancelApproved(saved.getId(), approver.getId());
        assertThat(campaignRepository.findById(created.getId()).orElseThrow().getCurrentUsageCount()).isEqualTo(0);
    }
}
