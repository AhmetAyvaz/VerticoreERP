package com.serp.web;

import com.serp.domain.purchase.Supplier;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DeletePolicyService;
import com.serp.service.DocumentNumberingService;
import com.serp.service.EfaturaMukellefiyetLookupService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.SupplierDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS2.1/SS2.2 (Tedarikci Tanimlama ve Listesi). */
@RestController
@RequestMapping("/api/purchases/suppliers")
public class SupplierController {

    private static final String SCREEN_KEY = "purchases.suppliers.form";

    private final SupplierRepository supplierRepository;
    private final DocumentNumberingService documentNumberingService;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final DeletePolicyService deletePolicyService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final EfaturaMukellefiyetLookupService efaturaMukellefiyetLookupService;

    public SupplierController(
            SupplierRepository supplierRepository,
            DocumentNumberingService documentNumberingService,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            DeletePolicyService deletePolicyService,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            EfaturaMukellefiyetLookupService efaturaMukellefiyetLookupService) {
        this.supplierRepository = supplierRepository;
        this.documentNumberingService = documentNumberingService;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.deletePolicyService = deletePolicyService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.efaturaMukellefiyetLookupService = efaturaMukellefiyetLookupService;
    }

    @GetMapping
    public List<SupplierDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return supplierRepository.findAll().stream()
                .filter(s -> companyId.equals(s.getCompanyId()) && !Boolean.TRUE.equals(s.getIsDeleted()))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<SupplierDto> get(@PathVariable Long id) {
        return supplierRepository.findById(id).map(s -> ResponseEntity.ok(toDto(s))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public SupplierDto create(@RequestBody SupplierDto request) {
        Long companyId = CurrentUser.get().companyId();
        // supplier_code her zaman otomatik uretilir (bkz. CustomerController'daki ayni desen).
        String supplierCode = request.getSupplierCode() != null
                ? request.getSupplierCode()
                : documentNumberingService.generate(companyId, "PURCH_SUPP_AUTO_CODE_FORMAT", "TED", supplierRepository.count() + 1);
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, toFieldValues(request, supplierCode));

        Supplier supplier = new Supplier();
        supplier.setCompanyId(companyId);
        supplier.setSupplierCode(supplierCode);
        supplier.setCompanyName(request.getCompanyName());
        supplier.setTaxNumber(request.getTaxNumber());
        supplier.setTaxOffice(request.getTaxOffice());
        supplier.setCountry(request.getCountry());
        supplier.setCity(request.getCity());
        supplier.setDistrict(request.getDistrict());
        supplier.setFullAddress(request.getFullAddress());
        supplier.setEmail(request.getEmail());
        supplier.setPhone(request.getPhone());
        supplier.setPostalCode(request.getPostalCode());
        // is_efaktura_user READ_ONLY_STATUS - istemciden asla kabul edilmez, VKN/TCKN'ye gore
        // sunucu tarafinda yeniden hesaplanir (bkz. EfaturaMukellefiyetLookupService, PROGRESS madde 32).
        supplier.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
        supplier.setIban(request.getIban());
        supplier.setBalance(BigDecimal.ZERO);
        supplier.setIsActive(true);
        supplier.setCreatedAt(LocalDateTime.now());
        return toDto(supplierRepository.save(supplier));
    }

    @PutMapping("/{id}")
    public ResponseEntity<SupplierDto> update(@PathVariable Long id, @RequestBody SupplierDto request) {
        Long companyId = CurrentUser.get().companyId();
        return supplierRepository
                .findById(id)
                .map(supplier -> {
                    fieldDefinitionValidationService.validateUpdate(
                            companyId, SCREEN_KEY, toFieldValues(request, supplier.getSupplierCode()));
                    supplier.setCompanyName(request.getCompanyName());
                    supplier.setTaxNumber(request.getTaxNumber());
                    supplier.setTaxOffice(request.getTaxOffice());
                    supplier.setCountry(request.getCountry());
                    supplier.setCity(request.getCity());
                    supplier.setDistrict(request.getDistrict());
                    supplier.setFullAddress(request.getFullAddress());
                    supplier.setEmail(request.getEmail());
                    supplier.setPhone(request.getPhone());
                    supplier.setPostalCode(request.getPostalCode());
                    supplier.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
                    supplier.setIban(request.getIban());
                    if (request.getIsActive() != null) {
                        supplier.setIsActive(request.getIsActive());
                    }
                    return ResponseEntity.ok(toDto(supplierRepository.save(supplier)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(SupplierDto request, String resolvedSupplierCode) {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("company_name", request.getCompanyName() == null ? "" : request.getCompanyName());
        values.put("tax_number", request.getTaxNumber() == null ? "" : request.getTaxNumber());
        values.put("iban", request.getIban() == null ? "" : request.getIban());
        values.put("tax_office", request.getTaxOffice() == null ? "" : request.getTaxOffice());
        values.put("country", request.getCountry() == null ? "" : request.getCountry());
        values.put("city", request.getCity() == null ? "" : request.getCity());
        values.put("district", request.getDistrict() == null ? "" : request.getDistrict());
        values.put("full_address", request.getFullAddress() == null ? "" : request.getFullAddress());
        values.put("email", request.getEmail() == null ? "" : request.getEmail());
        values.put("phone", request.getPhone() == null ? "" : request.getPhone());
        values.put("postal_code", request.getPostalCode() == null ? "" : request.getPostalCode());
        values.put("supplier_code", resolvedSupplierCode == null ? "" : resolvedSupplierCode);
        return values;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean force) {
        return supplierRepository
                .findById(id)
                .map(supplier -> {
                    boolean hasRelatedRecords = (supplier.getBalance() != null && supplier.getBalance().signum() != 0)
                            || purchaseInvoiceRepository.existsBySupplierId(id);
                    deletePolicyService.checkDeletable(
                            supplier.getCompanyId(), "PURCH_SUPP_DELETE_WITH_BALANCE_ACTION", hasRelatedRecords, force);
                    supplier.setIsDeleted(true);
                    supplierRepository.save(supplier);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private SupplierDto toDto(Supplier supplier) {
        SupplierDto dto = new SupplierDto();
        dto.setId(supplier.getId());
        dto.setCompanyId(supplier.getCompanyId());
        dto.setSupplierCode(supplier.getSupplierCode());
        dto.setCompanyName(supplier.getCompanyName());
        dto.setTaxNumber(supplier.getTaxNumber());
        dto.setTaxOffice(supplier.getTaxOffice());
        dto.setCountry(supplier.getCountry());
        dto.setCity(supplier.getCity());
        dto.setDistrict(supplier.getDistrict());
        dto.setFullAddress(supplier.getFullAddress());
        dto.setEmail(supplier.getEmail());
        dto.setPhone(supplier.getPhone());
        dto.setPostalCode(supplier.getPostalCode());
        dto.setIsEfaturaUser(supplier.getIsEfaturaUser());
        dto.setIban(supplier.getIban());
        dto.setBalance(supplier.getBalance());
        dto.setIsActive(supplier.getIsActive());
        return dto;
    }
}
