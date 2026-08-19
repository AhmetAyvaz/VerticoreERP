package com.serp.web;

import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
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

    public CustomerController(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @GetMapping
    public List<CustomerDto> list(@RequestParam Long companyId) {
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
        Customer customer = new Customer();
        customer.setCompanyId(request.getCompanyId());
        customer.setCustomerCode(request.getCustomerCode());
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
    public ResponseEntity<Void> softDelete(@PathVariable Long id) {
        return customerRepository
                .findById(id)
                .map(customer -> {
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
