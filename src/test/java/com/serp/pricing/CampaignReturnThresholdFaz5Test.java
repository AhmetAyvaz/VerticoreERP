package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PricingAuditLogRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.ReturnService;
import com.serp.service.pricing.CampaignService;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 143 FAZ 5 - kısmi iade sepet kampanyası eşiğinin altına düşürünce TESPİT +
 * PricingAuditLog iz kaydı (otomatik cari borçlandırma YOK). */
@SpringBootTest
@Transactional
class CampaignReturnThresholdFaz5Test {

    private static final Long COMPANY = 1L;

    @Autowired ReturnService returnService;
    @Autowired CampaignService campaignService;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired CreditNoteRepository creditNoteRepository;
    @Autowired PricingAuditLogRepository pricingAuditLogRepository;

    private long seq = System.nanoTime() % 100000;

    private CampaignDto basketCampaign(String minAmount) {
        CampaignDto d = new CampaignDto();
        d.setCode("KMPB5-" + (seq++));
        d.setName("Sepet Eşik Kampanyası");
        d.setCampaignType("BASKET");
        d.setStartDate(LocalDateTime.now().minusDays(1));
        d.setEndDate(LocalDateTime.now().plusDays(1));
        d.setPriority(1);
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setMinAmount(new BigDecimal(minAmount));
        d.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("10"));
        d.setRewards(List.of(reward));
        return d;
    }

    @Test
    void partialReturnBelowThreshold_writesAuditLog_noAutoDebit() {
        var campaign = campaignService.create(COMPANY, basketCampaign("5000"));

        User user = new User();
        user.setCompanyId(COMPANY);
        user.setUsername("f5.user-" + (seq++));
        user.setFullName("F5 User");
        user.setRole(UserRole.ADMIN);
        user = userRepository.save(user);

        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("F5-" + (seq++));
        customer.setCompanyName("F5 Müşteri");
        customer = customerRepository.save(customer);

        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("F5-" + (seq++));
        product.setProductName("F5 Ürün");
        product.setUnit("ADET");
        product.setSalesPrice(new BigDecimal("100"));
        product.setPurchasePrice(new BigDecimal("40"));
        product.setCurrentStock(new BigDecimal("100"));
        product = productRepository.save(product);

        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("F5 Depo");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);

        // Orijinal fatura: net 6000 (eşik 5000 üstü), sepet kampanyası uygulanmış.
        Invoice orig = new Invoice();
        orig.setCompanyId(COMPANY);
        orig.setInvoiceNumber("F5-FAT-" + (seq++));
        orig.setCustomerId(customer.getId());
        orig.setWarehouseId(warehouse.getId());
        orig.setInvoiceDate(LocalDate.now());
        orig.setSource(DocumentSource.STANDARD);
        orig.setInvoiceType("SATIS");
        orig.setNetTotal(new BigDecimal("6000.00"));
        orig.setVatTotal(new BigDecimal("1200.00"));
        orig.setGrandTotal(new BigDecimal("7200.00"));
        orig.setBasketCampaignId(campaign.getId());
        orig.setBasketCampaignDiscountAmount(new BigDecimal("600.00"));
        Invoice savedOrig = invoiceRepository.save(orig);

        // Kısmi iade: net 2000 -> kalan 4000 < 5000 eşiği.
        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.SALES);
        cn.setCreditNoteNumber("F5-IADE-" + (seq++));
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(customer.getId());
        cn.setWarehouseId(warehouse.getId());
        cn.setCreditNoteDate(LocalDate.now());
        cn.setOriginalInvoiceId(savedOrig.getId());
        cn.setNetTotal(new BigDecimal("2000.00"));
        cn.setVatTotal(new BigDecimal("400.00"));
        cn.setGrandTotal(new BigDecimal("2400.00"));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("20"));
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("2400.00"));
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote savedCn = creditNoteRepository.save(cn);

        returnService.approve(savedCn.getId(), user.getId());

        var logs = pricingAuditLogRepository
                .findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(COMPANY, "CREDIT_NOTE", savedCn.getId());
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getReason()).contains(campaign.getCode()).contains("eşiğin");
        // otomatik cari borçlandırma YOK - customer.balance yalnızca iadenin normal etkisini taşır
        // (iade cariye olan borcu azaltır: -2400), kampanya farkı EKLENMEZ.
        assertThat(customerRepository.findById(customer.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("-2400.00");
    }

    @Test
    void partialReturnStillAboveThreshold_noAuditLog() {
        var campaign = campaignService.create(COMPANY, basketCampaign("3000"));

        User user = new User();
        user.setCompanyId(COMPANY);
        user.setUsername("f5b.user-" + (seq++));
        user.setFullName("F5b User");
        user.setRole(UserRole.ADMIN);
        user = userRepository.save(user);

        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("F5b-" + (seq++));
        customer.setCompanyName("F5b Müşteri");
        customer = customerRepository.save(customer);

        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("F5b-" + (seq++));
        product.setProductName("F5b Ürün");
        product.setUnit("ADET");
        product.setSalesPrice(new BigDecimal("100"));
        product.setPurchasePrice(new BigDecimal("40"));
        product.setCurrentStock(new BigDecimal("100"));
        product = productRepository.save(product);

        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("F5b Depo");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);

        Invoice orig = new Invoice();
        orig.setCompanyId(COMPANY);
        orig.setInvoiceNumber("F5b-FAT-" + (seq++));
        orig.setCustomerId(customer.getId());
        orig.setWarehouseId(warehouse.getId());
        orig.setInvoiceDate(LocalDate.now());
        orig.setSource(DocumentSource.STANDARD);
        orig.setInvoiceType("SATIS");
        orig.setNetTotal(new BigDecimal("6000.00"));
        orig.setVatTotal(new BigDecimal("1200.00"));
        orig.setGrandTotal(new BigDecimal("7200.00"));
        orig.setBasketCampaignId(campaign.getId());
        orig.setBasketCampaignDiscountAmount(new BigDecimal("600.00"));
        Invoice savedOrig = invoiceRepository.save(orig);

        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.SALES);
        cn.setCreditNoteNumber("F5b-IADE-" + (seq++));
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(customer.getId());
        cn.setWarehouseId(warehouse.getId());
        cn.setCreditNoteDate(LocalDate.now());
        cn.setOriginalInvoiceId(savedOrig.getId());
        cn.setNetTotal(new BigDecimal("500.00"));
        cn.setVatTotal(new BigDecimal("100.00"));
        cn.setGrandTotal(new BigDecimal("600.00"));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("600.00"));
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote savedCn = creditNoteRepository.save(cn);

        returnService.approve(savedCn.getId(), user.getId());

        assertThat(pricingAuditLogRepository
                .findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(COMPANY, "CREDIT_NOTE", savedCn.getId()))
                .isEmpty();
    }
}
