package com.serp.web;

import com.serp.domain.purchase.Supplier;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DeletePolicyService;
import com.serp.service.DocumentNumberingService;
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

    public SupplierController(
            SupplierRepository supplierRepository,
            DocumentNumberingService documentNumberingService,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            DeletePolicyService deletePolicyService,
            FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.supplierRepository = supplierRepository;
        this.documentNumberingService = documentNumberingService;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.deletePolicyService = deletePolicyService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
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
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, toFieldValues(request));

        Supplier supplier = new Supplier();
        supplier.setCompanyId(companyId);
        supplier.setSupplierCode(
                request.getSupplierCode() != null
                        ? request.getSupplierCode()
                        : documentNumberingService.generate(
                                companyId, "PURCH_SUPP_AUTO_CODE_FORMAT", "TED", supplierRepository.count() + 1));
        supplier.setCompanyName(request.getCompanyName());
        supplier.setTaxNumber(request.getTaxNumber());
        supplier.setIban(request.getIban());
        supplier.setBalance(BigDecimal.ZERO);
        supplier.setIsActive(true);
        supplier.setCreatedAt(LocalDateTime.now());
        return toDto(supplierRepository.save(supplier));
    }

    @PutMapping("/{id}")
    public ResponseEntity<SupplierDto> update(@PathVariable Long id, @RequestBody SupplierDto request) {
        Long companyId = CurrentUser.get().companyId();
        fieldDefinitionValidationService.validateUpdate(companyId, SCREEN_KEY, toFieldValues(request));

        return supplierRepository
                .findById(id)
                .map(supplier -> {
                    supplier.setCompanyName(request.getCompanyName());
                    supplier.setTaxNumber(request.getTaxNumber());
                    supplier.setIban(request.getIban());
                    if (request.getIsActive() != null) {
                        supplier.setIsActive(request.getIsActive());
                    }
                    return ResponseEntity.ok(toDto(supplierRepository.save(supplier)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(SupplierDto request) {
        return Map.of(
                "company_name", request.getCompanyName() == null ? "" : request.getCompanyName(),
                "tax_number", request.getTaxNumber() == null ? "" : request.getTaxNumber(),
                "iban", request.getIban() == null ? "" : request.getIban());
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
        dto.setIban(supplier.getIban());
        dto.setBalance(supplier.getBalance());
        dto.setIsActive(supplier.getIsActive());
        return dto;
    }
}
