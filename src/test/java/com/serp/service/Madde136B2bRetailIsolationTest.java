package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.AuthenticatedPrincipal;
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

/** bkz. PROGRESS madde 136 MODÜL 2 - B2B analizi: Nihai Tüketici süzülür, ABC sınıfı, İade Oranı Net Ciro'ya göre. */
@SpringBootTest
@Transactional
class Madde136B2bRetailIsolationTest {
    @org.springframework.beans.factory.annotation.Autowired com.serp.repository.CashBankAccountRepository cashBankAccountRepository;

    private static final Long COMPANY = 1L;

    @Autowired B2bSalesAnalysisService b2bService;
    @Autowired SalesInvoiceController salesInvoiceController;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void b2bAnalysis_excludesRetailCustomer_andComputesAbc() {
        com.serp.support.CashDefaults.mark(cashBankAccountRepository, 1L, "SALES_STANDARD");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M136B2B-" + (seq++));
        p.setProductName("B2B Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setPurchasePrice(new BigDecimal("40"));
        p.setCurrentStock(new BigDecimal("1000"));
        p = productRepository.save(p);

        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M136B2B Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);

        Customer retail = customer("RETAIL");
        Customer b2b = customer("B2B");
        customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(COMPANY).ifPresent(c -> {
            c.setRetailDefault(false);
            customerRepository.saveAndFlush(c);
        });
        retail.setRetailDefault(true);
        customerRepository.saveAndFlush(retail);

        LocalDate today = LocalDate.now();
        createApprovedInvoice(retail.getId(), w.getId(), p.getId(), "5", today);
        createApprovedInvoice(b2b.getId(), w.getId(), p.getId(), "8", today);

        var resp = b2bService.analyze(COMPANY, today.minusDays(1), today.plusDays(1),
                java.util.Set.of(), null, "TRY", "ALL", "netAmount", "desc", 0, 100);

        assertThat(resp.rows()).noneMatch(r -> r.customerId().equals(retail.getId()));
        var b2bRow = resp.rows().stream().filter(r -> r.customerId().equals(b2b.getId())).findFirst().orElseThrow();
        assertThat(b2bRow.abcClass()).isNotNull();
        assertThat(resp.kpi().activeCustomerCount()).isGreaterThanOrEqualTo(1);
        assertThat(resp.salesRepPerformance()).isNotNull();
        assertThat(resp.segmentBreakdown()).isNotNull();
    }

    private void createApprovedInvoice(Long customerId, Long warehouseId, Long productId, String qty, LocalDate date) {
        InvoiceDto dto = new InvoiceDto();
        dto.setCustomerId(customerId);
        dto.setWarehouseId(warehouseId);
        dto.setInvoiceDate(date);
        dto.setPaymentType("CASH");
        dto.setInvoiceProfile("EARSIV");
        dto.setInvoiceType("SATIS");
        InvoiceItemDto item = new InvoiceItemDto();
        item.setProductId(productId);
        item.setQuantity(new BigDecimal(qty));
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        dto.setItems(List.of(item));
        InvoiceDto created = salesInvoiceController.create(dto);
        salesInvoiceService.approve(created.getId(), 1L);
    }

    private Customer customer(String tag) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M136B2B-" + tag + "-" + (seq++));
        c.setCompanyName(tag + " Müşteri");
        return customerRepository.save(c);
    }

    private void setParam(String key, String value) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).ifPresentOrElse(
                sp -> { sp.setParamValue(value); systemParameterRepository.saveAndFlush(sp); },
                () -> {
                    SystemParameter sp = new SystemParameter();
                    sp.setCompanyId(COMPANY);
                    sp.setParamKey(key);
                    sp.setParamValue(value);
                    sp.setDataType(ParameterDataType.STRING);
                    sp.setModule("SALES");
                    systemParameterRepository.saveAndFlush(sp);
                });
    }
}
