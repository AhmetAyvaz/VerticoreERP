package com.serp.web;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.report.CustomerAgingRowDto;
import com.serp.web.dto.report.ProductSalesRowDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md SS1.6 (Satis Raporlari: Musteri Yaslandirma, Urun Bazli
 * Satis, Plasiyer Performansi [placeholder - burada yok], Fatura Ozet).
 * Fatura ozet/detay dokum icin ayrica /sales/transactions zaten var.
 *
 * Basitlestirme notu: Musteri yaslandirma raporu, gercek acik bakiye/
 * tahsilat eslesmesi yerine onayli vadeli faturalarin fatura tarihinden
 * bu yana gecen sureye gore bucket'lanmasidir (customers.balance alani
 * su an hicbir akista guncellenmedigi icin gercek "acik risk" degil).
 */
@RestController
@RequestMapping("/api/sales/reports")
public class SalesReportController {

    private final InvoiceRepository invoiceRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;

    public SalesReportController(
            InvoiceRepository invoiceRepository, CustomerRepository customerRepository, ProductRepository productRepository) {
        this.invoiceRepository = invoiceRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
    }

    @GetMapping("/customer-aging")
    @Transactional(readOnly = true)
    public List<CustomerAgingRowDto> customerAging() {
        Long companyId = CurrentUser.get().companyId();
        LocalDate today = LocalDate.now();
        Map<Long, Customer> customersById = customerRepository.findAll().stream()
                .filter(c -> companyId.equals(c.getCompanyId()))
                .collect(java.util.stream.Collectors.toMap(Customer::getId, c -> c));

        Map<Long, CustomerAgingRowDto> rows = new LinkedHashMap<>();
        for (Invoice invoice : invoiceRepository.findAll()) {
            if (!companyId.equals(invoice.getCompanyId())
                    || invoice.getStatus() != DocumentStatus.APPROVED
                    || invoice.getPaymentType() != PaymentType.CREDIT
                    || invoice.getCustomerId() == null) {
                continue;
            }
            long ageDays = ChronoUnit.DAYS.between(invoice.getInvoiceDate(), today);
            CustomerAgingRowDto row = rows.computeIfAbsent(invoice.getCustomerId(), id -> {
                CustomerAgingRowDto r = new CustomerAgingRowDto();
                r.setCustomerId(id);
                Customer customer = customersById.get(id);
                r.setCustomerName(customer == null ? "#" + id : customer.getCompanyName());
                return r;
            });
            BigDecimal amount = invoice.getGrandTotal() == null ? BigDecimal.ZERO : invoice.getGrandTotal();
            if (ageDays <= 30) {
                row.setBucket0to30(row.getBucket0to30().add(amount));
            } else if (ageDays <= 60) {
                row.setBucket31to60(row.getBucket31to60().add(amount));
            } else if (ageDays <= 90) {
                row.setBucket61to90(row.getBucket61to90().add(amount));
            } else {
                row.setBucketOver90(row.getBucketOver90().add(amount));
            }
            row.setTotal(row.getTotal().add(amount));
        }
        return rows.values().stream().sorted(Comparator.comparing(CustomerAgingRowDto::getTotal).reversed()).toList();
    }

    @GetMapping("/product-sales")
    @Transactional(readOnly = true)
    public List<ProductSalesRowDto> productSales() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, Product> productsById = productRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()))
                .collect(java.util.stream.Collectors.toMap(Product::getId, p -> p));

        Map<Long, ProductSalesRowDto> rows = new LinkedHashMap<>();
        for (Invoice invoice : invoiceRepository.findAll()) {
            if (!companyId.equals(invoice.getCompanyId()) || invoice.getStatus() != DocumentStatus.APPROVED) {
                continue;
            }
            for (InvoiceItem item : invoice.getItems()) {
                ProductSalesRowDto row = rows.computeIfAbsent(item.getProductId(), id -> {
                    Product product = productsById.get(id);
                    return new ProductSalesRowDto(id, product == null ? "#" + id : product.getProductName(), BigDecimal.ZERO, BigDecimal.ZERO);
                });
                row.setTotalQuantity(row.getTotalQuantity().add(item.getQuantity()));
                row.setTotalAmount(row.getTotalAmount().add(item.getLineTotal() == null ? BigDecimal.ZERO : item.getLineTotal()));
            }
        }
        return rows.values().stream().sorted(Comparator.comparing(ProductSalesRowDto::getTotalAmount).reversed()).toList();
    }
}
