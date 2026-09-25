package com.serp.web;

import com.serp.domain.common.PartyAddress;
import com.serp.domain.common.PartyGroup;
import com.serp.domain.common.PartyType;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.PartyAddressRepository;
import com.serp.repository.PartyGroupRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.AccountMappingRuleService;
import com.serp.service.DeletePolicyService;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.EfaturaMukellefiyetLookupService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.PartyAddressUpsertService;
import com.serp.service.PartyBankAccountUpsertService;
import com.serp.service.PartyCommunicationChannelUpsertService;
import com.serp.service.PartyContactUpsertService;
import com.serp.service.PartyTaxNumberUniquenessService;
import com.serp.web.dto.SupplierDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS2.1/SS2.2 (Tedarikci Tanimlama ve Listesi). */
@RestController
@RequestMapping("/api/purchases/suppliers")
public class SupplierController {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.serp.service.UserPermissionService userPermissionService;

    /** Referans okumalar (seçim kutuları) her role açık; bakiye/limit yalnızca ekran iznine sahip kullanıcıya gösterilir. */
    private boolean canSeeFinancials() {
        return userPermissionService == null || CurrentUser.get().role() == com.serp.domain.user.UserRole.ADMIN
                || userPermissionService.hasPermission(CurrentUser.get().userId(), "PURCHASE.SUPPLIERS");
    }


    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    private static final String SCREEN_KEY = "purchases.suppliers.form";

    private final SupplierRepository supplierRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final DeletePolicyService deletePolicyService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final EfaturaMukellefiyetLookupService efaturaMukellefiyetLookupService;
    private final PartyAddressUpsertService partyAddressUpsertService;
    private final PartyAddressRepository partyAddressRepository;
    private final PartyGroupRepository partyGroupRepository;
    private final PartyContactUpsertService partyContactUpsertService;
    private final PartyTaxNumberUniquenessService partyTaxNumberUniquenessService;
    private final PartyBankAccountUpsertService partyBankAccountUpsertService;
    private final PartyCommunicationChannelUpsertService partyCommunicationChannelUpsertService;
    private final AccountMappingRuleService accountMappingRuleService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.PartyAccountProvisioner partyAccountProvisioner;

    public SupplierController(
            SupplierRepository supplierRepository,
            DocumentNumberGenerator documentNumberGenerator,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            DeletePolicyService deletePolicyService,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            EfaturaMukellefiyetLookupService efaturaMukellefiyetLookupService,
            PartyAddressUpsertService partyAddressUpsertService,
            PartyAddressRepository partyAddressRepository,
            PartyGroupRepository partyGroupRepository,
            PartyContactUpsertService partyContactUpsertService,
            PartyTaxNumberUniquenessService partyTaxNumberUniquenessService,
            PartyBankAccountUpsertService partyBankAccountUpsertService,
            PartyCommunicationChannelUpsertService partyCommunicationChannelUpsertService,
            AccountMappingRuleService accountMappingRuleService) {
        this.partyTaxNumberUniquenessService = partyTaxNumberUniquenessService;
        this.supplierRepository = supplierRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.deletePolicyService = deletePolicyService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.efaturaMukellefiyetLookupService = efaturaMukellefiyetLookupService;
        this.partyAddressUpsertService = partyAddressUpsertService;
        this.partyAddressRepository = partyAddressRepository;
        this.partyGroupRepository = partyGroupRepository;
        this.partyContactUpsertService = partyContactUpsertService;
        this.partyBankAccountUpsertService = partyBankAccountUpsertService;
        this.partyCommunicationChannelUpsertService = partyCommunicationChannelUpsertService;
        this.accountMappingRuleService = accountMappingRuleService;
    }

    @GetMapping
    public List<SupplierDto> list() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, PartyAddress> defaultAddressByPartyId = new HashMap<>();
        for (PartyAddress a :
                partyAddressRepository.findByCompanyIdAndPartyTypeAndIsDeletedFalseAndIsDefaultBillingTrue(companyId, PartyType.SUPPLIER)) {
            defaultAddressByPartyId.put(a.getPartyId(), a);
        }
        // bkz. PROGRESS.md madde 37 - "Son İşlem Tarihi" kolonu icin tum tedarikcilerin
        // son fatura tarihi TEK gruplu sorguyla getirilir (N+1 degil).
        Map<Long, LocalDate> lastTransactionBySupplierId = new HashMap<>();
        for (Object[] row : purchaseInvoiceRepository.findMaxInvoiceDateBySupplier(companyId)) {
            lastTransactionBySupplierId.put((Long) row[0], (LocalDate) row[1]);
        }
        Map<Long, String> groupNameById = groupNameMap(companyId);
        Map<Long, String> accountCodeById = accountMappingRuleService.cariAccountCodesByPartyId(companyId, PartyType.SUPPLIER);
        return supplierRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .map(s -> toDto(s, defaultAddressByPartyId.get(s.getId()), lastTransactionBySupplierId.get(s.getId()), groupNameById, accountCodeById))
                .toList();
    }

    /** bkz. PROGRESS madde 135 BÖLÜM E ([TC-PERF-006]) - sunucu-taraflı sayfalama + arama (opt-in). */
    @GetMapping("/search")
    public com.serp.web.dto.PagedResponse<SupplierDto> search(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "") String q) {
        Long companyId = CurrentUser.get().companyId();
        int safeSize = Math.min(Math.max(size, 1), 200);
        String needle = q == null || q.isBlank() ? "" : "%" + q.trim().toLowerCase() + "%";
        var pageResult = supplierRepository.searchByCompany(companyId, needle,
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), safeSize,
                        org.springframework.data.domain.Sort.by("companyName").ascending()));
        Map<Long, String> groupNameById = groupNameMap(companyId);
        Map<Long, String> accountCodeById = accountMappingRuleService.cariAccountCodesByPartyId(companyId, PartyType.SUPPLIER);
        List<SupplierDto> content = pageResult.getContent().stream()
                .map(s -> toDto(s, null, null, groupNameById, accountCodeById))
                .toList();
        return com.serp.web.dto.PagedResponse.of(pageResult, content);
    }

    @GetMapping("/{id}")
    public ResponseEntity<SupplierDto> get(@PathVariable Long id) {
        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-SEC-001]) - şirket-scoped erişim (IDOR koruması).
        Long companyId = CurrentUser.get().companyId();
        return supplierRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(s -> ResponseEntity.ok(toDto(s, null, null, groupNameMap(companyId), accountCodeMap(companyId))))
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm G - CustomerController
     * #balanceByCurrency İLE AYNI, tedarikçi tarafı. */
    @GetMapping("/{id}/balance-by-currency")
    public Map<String, java.math.BigDecimal> balanceByCurrency(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Map<String, java.math.BigDecimal> result = new java.util.LinkedHashMap<>();
        for (Object[] row : purchaseInvoiceRepository.sumOpenBalanceByCurrency(companyId, id)) {
            result.put((String) row[0], (java.math.BigDecimal) row[1]);
        }
        return result;
    }

    @PostMapping
    @Transactional
    public SupplierDto create(@RequestBody SupplierDto request) {
        Long companyId = CurrentUser.get().companyId();
        // supplier_code her zaman otomatik uretilir (bkz. CustomerController'daki ayni desen).
        String supplierCode = request.getSupplierCode() != null
                ? request.getSupplierCode()
                : documentNumberGenerator.generate(companyId, NumeratorObjectType.SUPPLIER_CODE, "PURCH_SUPP_AUTO_CODE_FORMAT", "TED", "SUPPLIER_CODE");
        resolveTaxOfficeTextFromId(request, companyId);
        resolveCurrencyTextFromId(request, companyId);
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, toFieldValues(request, supplierCode));
        partyTaxNumberUniquenessService.assertSupplierTaxNumberUnique(companyId, request.getTaxNumber(), null);
        if (request.getAccountCode() == null || request.getAccountCode().isBlank()) {
            request.setAccountCode(partyAccountProvisioner.createSubAccount(companyId, "320", request.getCompanyName()));
        }
        requireAccountCode(request);

        Supplier supplier = new Supplier();
        supplier.setCompanyId(companyId);
        supplier.setSupplierCode(supplierCode);
        supplier.setCompanyName(request.getCompanyName());
        TaxNumberCheck.require(request.getTaxNumber());
        supplier.setTaxNumber(request.getTaxNumber());
        applyTaxOffice(supplier, companyId, request.getTaxOfficeId(), request.getTaxOffice());
        supplier.setEmail(request.getEmail());
        supplier.setPhone(request.getPhone());
        // is_efaktura_user READ_ONLY_STATUS - istemciden asla kabul edilmez, VKN/TCKN'ye gore
        // sunucu tarafinda yeniden hesaplanir (bkz. EfaturaMukellefiyetLookupService, PROGRESS madde 32).
        supplier.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
        IbanCheck.require(request.getIban());
        supplier.setIban(request.getIban());
        var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
        supplier.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
        supplier.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
        supplier.setPaymentTermDays(request.getPaymentTermDays());
        supplier.setSpecialCode(request.getSpecialCode());
        supplier.setSupplierGroupId(resolveSupplierGroupId(companyId, request.getSupplierGroupId()));
        supplier.setAbcClass(request.getAbcClass());
        supplier.setLeadTimeDays(request.getLeadTimeDays());
        supplier.setPurchasingOwner(request.getPurchasingOwner());
        applySupplierExtras(supplier, request);
        supplier.setBalance(BigDecimal.ZERO);
        supplier.setIsActive(true);
        supplier.setCreatedAt(LocalDateTime.now());
        Supplier saved = supplierRepository.save(supplier);

        // bkz. "Hesap Eşleştirme Kuralları" Faz 2 - ZORUNLU "Muhasebe Hesap Kodu" alani sahnenin
        // arkasinda account_mapping_rules'a (CARI boyutu) yazilir/guncellenir, AYNI transaction'da.
        accountMappingRuleService.upsertCariMapping(companyId, PartyType.SUPPLIER, saved.getId(), request.getAccountCode());

        // bkz. PROGRESS.md madde 36 - "Adresler" sekmesi artik ayni Kaydet payload'inin
        // parcasi (addresses[]) - tedarikci ile AYNI transaction'da yazilir.
        partyAddressUpsertService.upsert(companyId, PartyType.SUPPLIER, saved.getId(), request.getAddresses());
        partyContactUpsertService.upsert(companyId, PartyType.SUPPLIER, saved.getId(), request.getContacts());
        partyBankAccountUpsertService.upsert(companyId, PartyType.SUPPLIER, saved.getId(), request.getBankAccounts());
        var defaultChannel = partyCommunicationChannelUpsertService.upsert(
                companyId, PartyType.SUPPLIER, saved.getId(), request.getCommunicationChannels());
        if (defaultChannel.email() != null || defaultChannel.phone() != null) {
            saved.setEmail(defaultChannel.email());
            saved.setPhone(defaultChannel.phone());
            supplierRepository.save(saved);
        }

        return toDto(saved, null, null, groupNameMap(companyId), accountCodeMap(companyId));
    }

    /** bkz. "Hesap Eşleştirme Kuralları" Faz 2 - artık her tedarikçi için bir muhasebe hesap
     * eşleştirmesi ZORUNLU (bkz. CustomerController.requireAccountCode - AYNI desen). */
    private void requireAccountCode(SupplierDto request) {
        if (request.getAccountCode() == null || request.getAccountCode().isBlank()) {
            throw new com.serp.service.BusinessRuleViolationException("Muhasebe Hesap Kodu zorunludur.");
        }
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<SupplierDto> update(@PathVariable Long id, @RequestBody SupplierDto request) {
        Long companyId = CurrentUser.get().companyId();
        return supplierRepository
                .findById(id)
                .map(supplier -> {
                    resolveTaxOfficeTextFromId(request, companyId);
                    resolveCurrencyTextFromId(request, companyId);
                    fieldDefinitionValidationService.validateUpdate(
                            companyId, SCREEN_KEY, toFieldValues(request, supplier.getSupplierCode()));
                    partyTaxNumberUniquenessService.assertSupplierTaxNumberUnique(companyId, request.getTaxNumber(), id);
                    requireAccountCode(request);
                    supplier.setCompanyName(request.getCompanyName());
                    TaxNumberCheck.require(request.getTaxNumber());
                    supplier.setTaxNumber(request.getTaxNumber());
                    applyTaxOffice(supplier, companyId, request.getTaxOfficeId(), request.getTaxOffice());
                    supplier.setEmail(request.getEmail());
                    supplier.setPhone(request.getPhone());
                    supplier.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
                    IbanCheck.require(request.getIban());
                    supplier.setIban(request.getIban());
                    var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
                    supplier.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
                    supplier.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
                    supplier.setPaymentTermDays(request.getPaymentTermDays());
                    supplier.setSpecialCode(request.getSpecialCode());
                    supplier.setSupplierGroupId(resolveSupplierGroupId(companyId, request.getSupplierGroupId()));
                    supplier.setAbcClass(request.getAbcClass());
                    supplier.setLeadTimeDays(request.getLeadTimeDays());
                    supplier.setPurchasingOwner(request.getPurchasingOwner());
                    applySupplierExtras(supplier, request);
                    if (request.getIsActive() != null) {
                        supplier.setIsActive(request.getIsActive());
                    }
                    Supplier saved = supplierRepository.save(supplier);
                    accountMappingRuleService.upsertCariMapping(companyId, PartyType.SUPPLIER, saved.getId(), request.getAccountCode());
                    partyAddressUpsertService.upsert(companyId, PartyType.SUPPLIER, saved.getId(), request.getAddresses());
                    partyContactUpsertService.upsert(companyId, PartyType.SUPPLIER, saved.getId(), request.getContacts());
                    partyBankAccountUpsertService.upsert(companyId, PartyType.SUPPLIER, saved.getId(), request.getBankAccounts());
                    var defaultChannel = partyCommunicationChannelUpsertService.upsert(
                            companyId, PartyType.SUPPLIER, saved.getId(), request.getCommunicationChannels());
                    if (defaultChannel.email() != null || defaultChannel.phone() != null) {
                        saved.setEmail(defaultChannel.email());
                        saved.setPhone(defaultChannel.phone());
                        supplierRepository.save(saved);
                    }
                    return ResponseEntity.ok(toDto(saved, null, null, groupNameMap(companyId), accountCodeMap(companyId)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. CustomerController.resolveCustomerGroupId - AYNI ikinci savunma katmani, SUPPLIER yonunde. */
    private Long resolveSupplierGroupId(Long companyId, Long requestedGroupId) {
        if (requestedGroupId == null) {
            return null;
        }
        PartyGroup group = partyGroupRepository
                .findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(requestedGroupId, companyId, PartyType.SUPPLIER)
                .orElseThrow(() -> new IllegalArgumentException("Seçilen Tedarikçi Grubu bulunamadı"));
        return group.getId();
    }

    private Map<Long, String> groupNameMap(Long companyId) {
        Map<Long, String> groupNameById = new HashMap<>();
        for (PartyGroup g : partyGroupRepository.findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(
                companyId, PartyType.SUPPLIER)) {
            groupNameById.put(g.getId(), g.getName());
        }
        return groupNameById;
    }

    /** bkz. groupNameMap ile AYNI desen - "Hesap Eşleştirme Kuralları" Faz 2. */
    private Map<Long, String> accountCodeMap(Long companyId) {
        return accountMappingRuleService.cariAccountCodesByPartyId(companyId, PartyType.SUPPLIER);
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(SupplierDto request, String resolvedSupplierCode) {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("company_name", request.getCompanyName() == null ? "" : request.getCompanyName());
        values.put("tax_number", request.getTaxNumber() == null ? "" : request.getTaxNumber());
        values.put("iban", request.getIban() == null ? "" : request.getIban());
        values.put("tax_office", request.getTaxOffice() == null ? "" : request.getTaxOffice());
        values.put("email", request.getEmail() == null ? "" : request.getEmail());
        values.put("phone", request.getPhone() == null ? "" : request.getPhone());
        values.put("supplier_code", resolvedSupplierCode == null ? "" : resolvedSupplierCode);
        values.put("currency", request.getCurrency() == null ? "" : request.getCurrency());
        values.put("payment_term_days", request.getPaymentTermDays() == null ? "" : request.getPaymentTermDays());
        values.put("special_code", request.getSpecialCode() == null ? "" : request.getSpecialCode());
        values.put("supplier_group_id", request.getSupplierGroupId() == null ? "" : request.getSupplierGroupId());
        values.put("abc_class", request.getAbcClass() == null ? "" : request.getAbcClass());
        values.put("lead_time_days", request.getLeadTimeDays() == null ? "" : request.getLeadTimeDays());
        values.put("purchasing_owner", request.getPurchasingOwner() == null ? "" : request.getPurchasingOwner());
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
                    // bkz. test.md MUH-05 - cariye özel hesap eşleştirmesi (varsa) artık yetim
                    // kalmasın.
                    accountMappingRuleService.deleteForParty(supplier.getCompanyId(), PartyType.SUPPLIER, id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private SupplierDto toDto(
            Supplier supplier, PartyAddress defaultAddress, LocalDate lastTransactionDate,
            Map<Long, String> groupNameById, Map<Long, String> accountCodeById) {
        SupplierDto dto = new SupplierDto();
        dto.setId(supplier.getId());
        dto.setCompanyId(supplier.getCompanyId());
        dto.setSupplierCode(supplier.getSupplierCode());
        dto.setCompanyName(supplier.getCompanyName());
        dto.setTaxNumber(supplier.getTaxNumber());
        dto.setTaxOffice(supplier.getTaxOffice());
        dto.setTaxOfficeId(supplier.getTaxOfficeId());
        dto.setEmail(supplier.getEmail());
        dto.setPhone(supplier.getPhone());
        dto.setIsEfaturaUser(supplier.getIsEfaturaUser());
        dto.setIban(supplier.getIban());
        dto.setBalance(canSeeFinancials() ? supplier.getBalance() : null);
        dto.setCurrency(supplier.getCurrency());
        dto.setCurrencyId(supplier.getCurrencyId());
        dto.setPaymentTermDays(supplier.getPaymentTermDays());
        dto.setSpecialCode(supplier.getSpecialCode());
        dto.setSupplierGroupId(supplier.getSupplierGroupId());
        dto.setSupplierGroupName(
                supplier.getSupplierGroupId() == null ? null : groupNameById.get(supplier.getSupplierGroupId()));
        dto.setAccountCode(accountCodeById.get(supplier.getId()));
        dto.setAbcClass(supplier.getAbcClass());
        dto.setLeadTimeDays(supplier.getLeadTimeDays());
        dto.setPurchasingOwner(supplier.getPurchasingOwner());
        dto.setKepAddress(supplier.getKepAddress());
        dto.setMersisNo(supplier.getMersisNo());
        dto.setTradeRegistryNo(supplier.getTradeRegistryNo());
        dto.setMinOrderQty(supplier.getMinOrderQty());
        dto.setIsActive(supplier.getIsActive());
        dto.setLastTransactionDate(lastTransactionDate);
        if (defaultAddress != null) {
            dto.setDefaultCity(defaultAddress.getCity());
            dto.setDefaultDistrict(defaultAddress.getDistrict());
            dto.setDefaultCountry(defaultAddress.getCountry());
        }
        return dto;
    }

    /** bkz. PROGRESS madde 135 ([TC-SAT-081/082/087]). */
    private static void applySupplierExtras(Supplier s, SupplierDto r) {
        if (r.getTaxNumber() != null && !r.getTaxNumber().isBlank()) {
            String t = r.getTaxNumber().trim();
            if ((t.matches("\\d{10}") || t.matches("\\d{11}")) && !com.serp.service.TcknValidator.isValidTcknOrVkn(t)) {
                throw new com.serp.service.BusinessRuleViolationException(
                        "Geçersiz VKN/TCKN: " + t + " (sağlama/kontrol hanesi hatalı).");
            }
        }
        s.setKepAddress(r.getKepAddress() == null || r.getKepAddress().isBlank() ? null : r.getKepAddress().trim());
        s.setMersisNo(r.getMersisNo() == null || r.getMersisNo().isBlank() ? null : r.getMersisNo().trim());
        s.setTradeRegistryNo(r.getTradeRegistryNo() == null || r.getTradeRegistryNo().isBlank() ? null : r.getTradeRegistryNo().trim());
        s.setMinOrderQty(r.getMinOrderQty());
    }

    private void resolveTaxOfficeTextFromId(SupplierDto request, Long companyId) {
        if (request.getTaxOfficeId() != null) {
            var item = masterDataLinkResolver.resolve(companyId, "TAX_OFFICE", request.getTaxOfficeId(), null);
            if (item != null) {
                request.setTaxOffice(com.serp.service.MasterDataLinkResolver.textOf(item));
            }
        }
    }

    private void applyTaxOffice(com.serp.domain.purchase.Supplier supplier, Long companyId, Long taxOfficeId, String taxOffice) {
        var item = masterDataLinkResolver.resolve(companyId, "TAX_OFFICE", taxOfficeId, taxOffice);
        supplier.setTaxOffice(item != null ? com.serp.service.MasterDataLinkResolver.textOf(item) : taxOffice);
        supplier.setTaxOfficeId(item != null ? item.getId() : null);
    }

    private void resolveCurrencyTextFromId(SupplierDto request, Long companyId) {
        if (request.getCurrencyId() != null) {
            var item = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), null);
            if (item != null) {
                request.setCurrency(com.serp.service.MasterDataLinkResolver.textOf(item));
            }
        }
    }
}
