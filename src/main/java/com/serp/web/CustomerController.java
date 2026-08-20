package com.serp.web;

import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DeletePolicyService;
import com.serp.service.DocumentNumberingService;
import com.serp.web.dto.CustomerDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.1/SS1.2 (Musteri Tanimlama ve Listesi). */
@RestController
@RequestMapping("/api/sales/customers")
public class CustomerController {

    private final CustomerRepository customerRepository;
    private final DocumentNumberingService documentNumberingService;
    private final InvoiceRepository invoiceRepository;
    private final DeletePolicyService deletePolicyService;

    public CustomerController(
            CustomerRepository customerRepository,
            DocumentNumberingService documentNumberingService,
            InvoiceRepository invoiceRepository,
            DeletePolicyService deletePolicyService) {
        this.customerRepository = customerRepository;
        this.documentNumberingService = documentNumberingService;
        this.invoiceRepository = invoiceRepository;
        this.deletePolicyService = deletePolicyService;
    }

    @GetMapping
    public List<CustomerDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return customerRepository.findAll().stream()
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<CustomerDto> get(@PathVariable Long id) {
        return customerRepository.findById(id).map(c -> ResponseEntity.ok(toDto(c))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public CustomerDto create(@RequestBody CustomerDto request) {
        Long companyId = CurrentUser.get().companyId();
        Customer customer = new Customer();
        customer.setCompanyId(companyId);
        customer.setCustomerCode(
                request.getCustomerCode() != null
                        ? request.getCustomerCode()
                        : documentNumberingService.generate(
                                companyId, "SALES_CUST_AUTO_CODE_FORMAT", "MUS", customerRepository.count() + 1));
        customer.setCompanyName(request.getCompanyName());
        customer.setTaxNumber(request.getTaxNumber());
        customer.setRiskLimit(request.getRiskLimit() == null ? BigDecimal.ZERO : request.getRiskLimit());
        customer.setBalance(BigDecimal.ZERO);
        customer.setIsActive(true);
        customer.setCreatedAt(LocalDateTime.now());
        return toDto(customerRepository.save(customer));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CustomerDto> update(@PathVariable Long id, @RequestBody CustomerDto request) {
        return customerRepository
                .findById(id)
                .map(customer -> {
                    customer.setCompanyName(request.getCompanyName());
                    customer.setTaxNumber(request.getTaxNumber());
                    if (request.getRiskLimit() != null) {
                        customer.setRiskLimit(request.getRiskLimit());
                    }
                    if (request.getIsActive() != null) {
                        customer.setIsActive(request.getIsActive());
                    }
                    return ResponseEntity.ok(toDto(customerRepository.save(customer)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean force) {
        return customerRepository
                .findById(id)
                .map(customer -> {
                    boolean hasRelatedRecords =
                            (customer.getBalance() != null && customer.getBalance().signum() != 0) || invoiceRepository.existsByCustomerId(id);
                    deletePolicyService.checkDeletable(
                            customer.getCompanyId(), "SALES_CUST_DELETE_WITH_BALANCE_ACTION", hasRelatedRecords, force);
                    customer.setIsDeleted(true);
                    customerRepository.save(customer);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private CustomerDto toDto(Customer customer) {
        CustomerDto dto = new CustomerDto();
        dto.setId(customer.getId());
        dto.setCompanyId(customer.getCompanyId());
        dto.setCustomerCode(customer.getCustomerCode());
        dto.setCompanyName(customer.getCompanyName());
        dto.setTaxNumber(customer.getTaxNumber());
        dto.setRiskLimit(customer.getRiskLimit());
        dto.setBalance(customer.getBalance());
        dto.setIsActive(customer.getIsActive());
        return dto;
    }
}
