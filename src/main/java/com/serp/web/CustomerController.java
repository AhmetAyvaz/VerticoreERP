package com.serp.web;

import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DeletePolicyService;
import com.serp.service.DocumentNumberingService;
import com.serp.service.EfaturaMukellefiyetLookupService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.CustomerDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.1/SS1.2 (Musteri Tanimlama ve Listesi). */
@RestController
@RequestMapping("/api/sales/customers")
public class CustomerController {

    private static final String SCREEN_KEY = "sales.customers.form";

    private final CustomerRepository customerRepository;
    private final DocumentNumberingService documentNumberingService;
    private final InvoiceRepository invoiceRepository;
    private final DeletePolicyService deletePolicyService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final EfaturaMukellefiyetLookupService efaturaMukellefiyetLookupService;

    public CustomerController(
            CustomerRepository customerRepository,
            DocumentNumberingService documentNumberingService,
            InvoiceRepository invoiceRepository,
            DeletePolicyService deletePolicyService,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            EfaturaMukellefiyetLookupService efaturaMukellefiyetLookupService) {
        this.customerRepository = customerRepository;
        this.documentNumberingService = documentNumberingService;
        this.invoiceRepository = invoiceRepository;
        this.deletePolicyService = deletePolicyService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.efaturaMukellefiyetLookupService = efaturaMukellefiyetLookupService;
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
        // customer_code her zaman otomatik uretilir (kullanici doldurmaz) - field_definitions
        // dogrulamasi bu yuzden COZULMUS koda karsi calisir, aksi halde SalesInvoiceController'daki
        // POS-customerId sorununun ayni turu tekrar eder (asla dolu olmayan bir "zorunlu" alan).
        String customerCode = request.getCustomerCode() != null
                ? request.getCustomerCode()
                : documentNumberingService.generate(companyId, "SALES_CUST_AUTO_CODE_FORMAT", "MUS", customerRepository.count() + 1);
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, toFieldValues(request, customerCode));

        Customer customer = new Customer();
        customer.setCompanyId(companyId);
        customer.setCustomerCode(customerCode);
        customer.setCompanyName(request.getCompanyName());
        customer.setTaxNumber(request.getTaxNumber());
        customer.setTaxOffice(request.getTaxOffice());
        customer.setCountry(request.getCountry());
        customer.setCity(request.getCity());
        customer.setDistrict(request.getDistrict());
        customer.setFullAddress(request.getFullAddress());
        customer.setEmail(request.getEmail());
        customer.setPhone(request.getPhone());
        customer.setIban(request.getIban());
        customer.setPostalCode(request.getPostalCode());
        // is_efaktura_user READ_ONLY_STATUS - istemciden asla kabul edilmez, VKN/TCKN'ye gore
        // sunucu tarafinda yeniden hesaplanir (bkz. EfaturaMukellefiyetLookupService, PROGRESS madde 32).
        customer.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
        customer.setRiskLimit(request.getRiskLimit() == null ? BigDecimal.ZERO : request.getRiskLimit());
        customer.setSalesmanCode(request.getSalesmanCode());
        customer.setBalance(BigDecimal.ZERO);
        customer.setIsActive(true);
        customer.setCreatedAt(LocalDateTime.now());
        return toDto(customerRepository.save(customer));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CustomerDto> update(@PathVariable Long id, @RequestBody CustomerDto request) {
        Long companyId = CurrentUser.get().companyId();
        return customerRepository
                .findById(id)
                .map(customer -> {
                    fieldDefinitionValidationService.validateUpdate(
                            companyId, SCREEN_KEY, toFieldValues(request, customer.getCustomerCode()));
                    customer.setCompanyName(request.getCompanyName());
                    customer.setTaxNumber(request.getTaxNumber());
                    customer.setTaxOffice(request.getTaxOffice());
                    customer.setCountry(request.getCountry());
                    customer.setCity(request.getCity());
                    customer.setDistrict(request.getDistrict());
                    customer.setFullAddress(request.getFullAddress());
                    customer.setEmail(request.getEmail());
                    customer.setPhone(request.getPhone());
                    customer.setIban(request.getIban());
                    customer.setPostalCode(request.getPostalCode());
                    customer.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
                    if (request.getRiskLimit() != null) {
                        customer.setRiskLimit(request.getRiskLimit());
                    }
                    customer.setSalesmanCode(request.getSalesmanCode());
                    if (request.getIsActive() != null) {
                        customer.setIsActive(request.getIsActive());
                    }
                    return ResponseEntity.ok(toDto(customerRepository.save(customer)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(CustomerDto request, String resolvedCustomerCode) {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("company_name", request.getCompanyName() == null ? "" : request.getCompanyName());
        values.put("risk_limiti", request.getRiskLimit() == null ? "" : request.getRiskLimit());
        values.put("tax_number", request.getTaxNumber() == null ? "" : request.getTaxNumber());
        values.put("plasiyer_kodu", request.getSalesmanCode() == null ? "" : request.getSalesmanCode());
        values.put("tax_office", request.getTaxOffice() == null ? "" : request.getTaxOffice());
        values.put("country", request.getCountry() == null ? "" : request.getCountry());
        values.put("city", request.getCity() == null ? "" : request.getCity());
        values.put("district", request.getDistrict() == null ? "" : request.getDistrict());
        values.put("full_address", request.getFullAddress() == null ? "" : request.getFullAddress());
        values.put("email", request.getEmail() == null ? "" : request.getEmail());
        values.put("phone", request.getPhone() == null ? "" : request.getPhone());
        values.put("iban", request.getIban() == null ? "" : request.getIban());
        values.put("postal_code", request.getPostalCode() == null ? "" : request.getPostalCode());
        values.put("customer_code", resolvedCustomerCode == null ? "" : resolvedCustomerCode);
        return values;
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
        dto.setTaxOffice(customer.getTaxOffice());
        dto.setCountry(customer.getCountry());
        dto.setCity(customer.getCity());
        dto.setDistrict(customer.getDistrict());
        dto.setFullAddress(customer.getFullAddress());
        dto.setEmail(customer.getEmail());
        dto.setPhone(customer.getPhone());
        dto.setIban(customer.getIban());
        dto.setPostalCode(customer.getPostalCode());
        dto.setIsEfaturaUser(customer.getIsEfaturaUser());
        dto.setRiskLimit(customer.getRiskLimit());
        dto.setSalesmanCode(customer.getSalesmanCode());
        dto.setBalance(customer.getBalance());
        dto.setIsActive(customer.getIsActive());
        return dto;
    }
}
