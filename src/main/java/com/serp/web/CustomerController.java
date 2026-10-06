package com.serp.web;

import com.serp.domain.common.PartyAddress;
import com.serp.domain.common.PartyGroup;
import com.serp.domain.common.PartyType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PartyAddressRepository;
import com.serp.repository.PartyGroupRepository;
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
import com.serp.web.dto.CustomerDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.1/SS1.2 (Musteri Tanimlama ve Listesi). */
@RestController
@RequestMapping("/api/sales/customers")
public class CustomerController {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.serp.service.UserPermissionService userPermissionService;

    /** Referans okumalar (seçim kutuları) her role açık; bakiye/limit yalnızca ekran iznine sahip kullanıcıya gösterilir. */
    private boolean canSeeFinancials() {
        return userPermissionService == null || CurrentUser.get().role() == com.serp.domain.user.UserRole.ADMIN
                || userPermissionService.hasPermission(CurrentUser.get().userId(), "SALES.CUSTOMERS");
    }


    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.PartyAccountProvisioner partyAccountProvisioner;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    private static final String SCREEN_KEY = "sales.customers.form";

    private final CustomerRepository customerRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final InvoiceRepository invoiceRepository;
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

    public CustomerController(
            CustomerRepository customerRepository,
            DocumentNumberGenerator documentNumberGenerator,
            InvoiceRepository invoiceRepository,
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
        this.customerRepository = customerRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.invoiceRepository = invoiceRepository;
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
    public List<CustomerDto> list() {
        Long companyId = CurrentUser.get().companyId();
        // bkz. PROGRESS.md madde 36 - liste ekranindaki Il/Ilce/Ulke kolonlari icin
        // TUM varsayilan adresler tek sorguyla cekilip partyId'ye gore eslenir (N+1 degil).
        Map<Long, PartyAddress> defaultAddressByPartyId = new HashMap<>();
        for (PartyAddress a :
                partyAddressRepository.findByCompanyIdAndPartyTypeAndIsDeletedFalseAndIsDefaultBillingTrue(companyId, PartyType.CUSTOMER)) {
            defaultAddressByPartyId.put(a.getPartyId(), a);
        }
        // bkz. PROGRESS.md madde 37 - "Son İşlem Tarihi" kolonu icin tum musterilerin
        // son fatura tarihi TEK gruplu sorguyla getirilir (N+1 degil).
        Map<Long, LocalDate> lastTransactionByCustomerId = new HashMap<>();
        for (Object[] row : invoiceRepository.findMaxInvoiceDateByCustomer(companyId)) {
            lastTransactionByCustomerId.put((Long) row[0], (LocalDate) row[1]);
        }
        // bkz. GÖREV bölüm 1-2 - Musteri Grubu adi icin de AYNI N+1-onleyici desen: tum
        // gruplar tek sorguyla cekilip id->ad haritasi olarak paylasilir.
        Map<Long, String> groupNameById = new HashMap<>();
        for (PartyGroup g : partyGroupRepository.findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(
                companyId, PartyType.CUSTOMER)) {
            groupNameById.put(g.getId(), g.getName());
        }
        Map<Long, String> accountCodeById = accountMappingRuleService.cariAccountCodesByPartyId(companyId, PartyType.CUSTOMER);
        return customerRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .map(c -> toDto(c, defaultAddressByPartyId.get(c.getId()), lastTransactionByCustomerId.get(c.getId()), groupNameById, accountCodeById))
                .toList();
    }

    /** bkz. PROGRESS madde 135 BÖLÜM E ([TC-PERF-006]) - sunucu-taraflı sayfalama + arama.
     * Ana {@link #list()} ekranı geriye dönük uyumlu kalır; bu uç büyük veri için opt-in'dir. */
    @GetMapping("/search")
    public com.serp.web.dto.PagedResponse<CustomerDto> search(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "") String q) {
        Long companyId = CurrentUser.get().companyId();
        int safeSize = Math.min(Math.max(size, 1), 200);
        String needle = q == null || q.isBlank() ? "" : "%" + q.trim().toLowerCase() + "%";
        var pageResult = customerRepository.searchByCompany(companyId, needle,
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), safeSize,
                        org.springframework.data.domain.Sort.by("companyName").ascending()));
        Map<Long, String> groupNameById = groupNameMap(companyId);
        Map<Long, String> accountCodeById = accountMappingRuleService.cariAccountCodesByPartyId(companyId, PartyType.CUSTOMER);
        List<CustomerDto> content = pageResult.getContent().stream()
                .map(c -> toDto(c, null, null, groupNameById, accountCodeById))
                .toList();
        return com.serp.web.dto.PagedResponse.of(pageResult, content);
    }

    @GetMapping("/{id}")
    public ResponseEntity<CustomerDto> get(@PathVariable Long id) {
        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-SEC-001]) - şirket-scoped erişim (IDOR koruması).
        Long companyId = CurrentUser.get().companyId();
        return customerRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(c -> ResponseEntity.ok(toDto(c, null, null, groupNameMap(companyId), accountCodeMap(companyId))))
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm G - cari bakiyede döviz bazlı
     * kırılım (salt gösterim; {@code balance} blended TL alanı DEĞİŞMEZ, bkz. {@link
     * com.serp.repository.InvoiceRepository#sumOpenBalanceByCurrency}). */
    @GetMapping("/{id}/balance-by-currency")
    public Map<String, java.math.BigDecimal> balanceByCurrency(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Map<String, java.math.BigDecimal> result = new java.util.LinkedHashMap<>();
        for (Object[] row : invoiceRepository.sumOpenBalanceByCurrency(companyId, id)) {
            result.put((String) row[0], (java.math.BigDecimal) row[1]);
        }
        return result;
    }

    @PostMapping
    @Transactional
    public CustomerDto create(@RequestBody CustomerDto request) {
        Long companyId = CurrentUser.get().companyId();
        // customer_code her zaman otomatik uretilir (kullanici doldurmaz) - field_definitions
        // dogrulamasi bu yuzden COZULMUS koda karsi calisir, aksi halde SalesInvoiceController'daki
        // POS-customerId sorununun ayni turu tekrar eder (asla dolu olmayan bir "zorunlu" alan).
        String customerCode = request.getCustomerCode() != null
                ? request.getCustomerCode()
                : documentNumberGenerator.generate(companyId, NumeratorObjectType.CUSTOMER_CODE, "SALES_CUST_AUTO_CODE_FORMAT", "MUS", "CUSTOMER_CODE");
        resolveTaxOfficeTextFromId(request, companyId);
        resolveCurrencyTextFromId(request, companyId);
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, toFieldValues(request, customerCode));
        partyTaxNumberUniquenessService.assertCustomerTaxNumberUnique(companyId, request.getTaxNumber(), null);
        validateCustomerPayload(request);
        if (request.getAccountCode() == null || request.getAccountCode().isBlank()) {
            request.setAccountCode(partyAccountProvisioner.createSubAccount(companyId, "120", request.getCompanyName()));
        }
        requireAccountCode(request);

        Customer customer = new Customer();
        customer.setCompanyId(companyId);
        customer.setCustomerCode(customerCode);
        customer.setCompanyName(request.getCompanyName());
        TaxNumberCheck.require(request.getTaxNumber());
        customer.setTaxNumber(request.getTaxNumber());
        applyTaxOffice(customer, companyId, request.getTaxOfficeId(), request.getTaxOffice());
        customer.setEmail(request.getEmail());
        customer.setPhone(request.getPhone());
        IbanCheck.require(request.getIban());
        customer.setIban(request.getIban());
        // is_efaktura_user READ_ONLY_STATUS - istemciden asla kabul edilmez, VKN/TCKN'ye gore
        // sunucu tarafinda yeniden hesaplanir (bkz. EfaturaMukellefiyetLookupService, PROGRESS madde 32).
        customer.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
        customer.setRiskLimit(request.getRiskLimit() == null ? BigDecimal.ZERO : request.getRiskLimit());
        customer.setMaxChequeTermDays(positiveOrNull(request.getMaxChequeTermDays()));
        customer.setSalesmanCode(request.getSalesmanCode());
        var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
        customer.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
        customer.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
        customer.setPaymentTermDays(request.getPaymentTermDays());
        customer.setCustomerGroupId(resolveCustomerGroupId(companyId, request.getCustomerGroupId()));
        customer.setSpecialCode(request.getSpecialCode());
        assertValidTaxIdentity(request.getTaxNumber());
        applyCustomerExtras(customer, request);
        customer.setBalance(BigDecimal.ZERO);
        customer.setIsActive(true);
        customer.setCreatedAt(LocalDateTime.now());
        applyRetailDefault(companyId, customer, request.getRetailDefault());
        Customer saved = customerRepository.save(customer);

        // bkz. "Hesap Eşleştirme Kuralları" Faz 2 - ZORUNLU "Muhasebe Hesap Kodu" alani sahnenin
        // arkasinda account_mapping_rules'a (CARI boyutu) yazilir/guncellenir, AYNI transaction'da.
        accountMappingRuleService.upsertCariMapping(companyId, PartyType.CUSTOMER, saved.getId(), request.getAccountCode());

        // bkz. PROGRESS.md madde 36 - "Adresler" sekmesi artik ayri istek degil, ayni
        // Kaydet payload'inin parcasi (addresses[]) - musteri ile AYNI transaction'da yazilir.
        partyAddressUpsertService.upsert(companyId, PartyType.CUSTOMER, saved.getId(), request.getAddresses());
        // bkz. GÖREV bölüm 4.A (madde 44) - "İletişim Kişileri" bölümü, adreslerle AYNI transaction'da.
        partyContactUpsertService.upsert(companyId, PartyType.CUSTOMER, saved.getId(), request.getContacts());
        // bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 6/7 - Banka
        // Bilgileri ve genel İletişim dinamik listeleri, AYNI transaction'da.
        partyBankAccountUpsertService.upsert(companyId, PartyType.CUSTOMER, saved.getId(), request.getBankAccounts());
        var defaultChannel = partyCommunicationChannelUpsertService.upsert(
                companyId, PartyType.CUSTOMER, saved.getId(), request.getCommunicationChannels());
        // Geriye dönük uyumluluk: GENEL+varsayılan kanalın email/telefonu customers.email/phone'a
        // senkronlanır (bkz. o kolonları hâlâ okuyan kod - invoice varsayılan e-posta alıcısı vb.).
        if (defaultChannel.email() != null || defaultChannel.phone() != null) {
            saved.setEmail(defaultChannel.email());
            saved.setPhone(defaultChannel.phone());
            customerRepository.save(saved);
        }

        return toDto(saved, null, null, groupNameMap(companyId), accountCodeMap(companyId));
    }

    /** Nihai Tüketici (perakende) işareti; null = değişiklik yok. Şirkette tek cari olur: yenisi işaretlenince eskisinden kalkar (benzersiz indeks için önce flush). */
    private void applyRetailDefault(Long companyId, Customer customer, Boolean requested) {
        if (requested == null) {
            return;
        }
        if (requested) {
            customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(companyId)
                    .filter(c -> !c.getId().equals(customer.getId()))
                    .ifPresent(c -> {
                        c.setRetailDefault(false);
                        customerRepository.saveAndFlush(c);
                    });
        }
        customer.setRetailDefault(requested);
    }

    /** bkz. test.md WARNING-3 / WARNING-6 - negatif risk limiti ve unvanda HTML reddedilir
     * (field_definitions doğrulamasına EK savunma katmanı; API doğrudan çağrılabilir). */
    private void validateCustomerPayload(CustomerDto request) {
        if (request.getRiskLimit() != null && request.getRiskLimit().signum() < 0) {
            throw new com.serp.service.BusinessRuleViolationException("Risk limiti negatif olamaz.");
        }
        if (request.getCompanyName() != null
                && (request.getCompanyName().contains("<") || request.getCompanyName().contains(">"))) {
            throw new com.serp.service.BusinessRuleViolationException("Unvan '<' veya '>' karakteri içeremez.");
        }
    }

    /** bkz. "Hesap Eşleştirme Kuralları" Faz 2 - artık her müşteri için bir muhasebe hesap
     * eşleştirmesi ZORUNLU (field_definitions şirket bazında kapatılamayan sabit bir kural;
     * bkz. AccountMappingRuleService.upsertCariMapping - hedef kod hesap planına karşı da
     * ayrıca doğrulanır). */
    private void requireAccountCode(CustomerDto request) {
        if (request.getAccountCode() == null || request.getAccountCode().isBlank()) {
            throw new com.serp.service.BusinessRuleViolationException("Muhasebe Hesap Kodu zorunludur.");
        }
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<CustomerDto> update(@PathVariable Long id, @RequestBody CustomerDto request) {
        Long companyId = CurrentUser.get().companyId();
        return customerRepository
                .findById(id)
                .map(customer -> {
                    resolveTaxOfficeTextFromId(request, companyId);
                    resolveCurrencyTextFromId(request, companyId);
                    fieldDefinitionValidationService.validateUpdate(
                            companyId, SCREEN_KEY, toFieldValues(request, customer.getCustomerCode()));
                    partyTaxNumberUniquenessService.assertCustomerTaxNumberUnique(companyId, request.getTaxNumber(), id);
                    validateCustomerPayload(request);
                    requireAccountCode(request);
                    customer.setCompanyName(request.getCompanyName());
                    TaxNumberCheck.require(request.getTaxNumber());
                    customer.setTaxNumber(request.getTaxNumber());
                    applyTaxOffice(customer, companyId, request.getTaxOfficeId(), request.getTaxOffice());
                    customer.setEmail(request.getEmail());
                    customer.setPhone(request.getPhone());
                    IbanCheck.require(request.getIban());
                    customer.setIban(request.getIban());
                    customer.setIsEfaturaUser(efaturaMukellefiyetLookupService.isEfaturaMukellefi(request.getTaxNumber()));
                    if (request.getRiskLimit() != null) {
                        customer.setRiskLimit(request.getRiskLimit());
                    }
                    customer.setMaxChequeTermDays(positiveOrNull(request.getMaxChequeTermDays()));
                    customer.setSalesmanCode(request.getSalesmanCode());
                    var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
                    customer.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
                    customer.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
                    customer.setPaymentTermDays(request.getPaymentTermDays());
                    customer.setCustomerGroupId(resolveCustomerGroupId(companyId, request.getCustomerGroupId()));
                    customer.setSpecialCode(request.getSpecialCode());
                    assertValidTaxIdentity(request.getTaxNumber());
                    applyCustomerExtras(customer, request);
                    if (request.getIsActive() != null) {
                        customer.setIsActive(request.getIsActive());
                    }
                    applyRetailDefault(companyId, customer, request.getRetailDefault());
                    Customer saved = customerRepository.save(customer);
                    accountMappingRuleService.upsertCariMapping(companyId, PartyType.CUSTOMER, saved.getId(), request.getAccountCode());
                    // bkz. PROGRESS.md madde 36 - id'si olan adresler guncellenir, id'siz
                    // olanlar eklenir, listeden cikarilanlar soft-delete edilir (Upsert).
                    partyAddressUpsertService.upsert(companyId, PartyType.CUSTOMER, saved.getId(), request.getAddresses());
                    partyContactUpsertService.upsert(companyId, PartyType.CUSTOMER, saved.getId(), request.getContacts());
                    partyBankAccountUpsertService.upsert(companyId, PartyType.CUSTOMER, saved.getId(), request.getBankAccounts());
                    var defaultChannel = partyCommunicationChannelUpsertService.upsert(
                            companyId, PartyType.CUSTOMER, saved.getId(), request.getCommunicationChannels());
                    if (defaultChannel.email() != null || defaultChannel.phone() != null) {
                        saved.setEmail(defaultChannel.email());
                        saved.setPhone(defaultChannel.phone());
                        customerRepository.save(saved);
                    }
                    return ResponseEntity.ok(toDto(saved, null, null, groupNameMap(companyId), accountCodeMap(companyId)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private Map<Long, String> groupNameMap(Long companyId) {
        Map<Long, String> groupNameById = new HashMap<>();
        for (PartyGroup g : partyGroupRepository.findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(
                companyId, PartyType.CUSTOMER)) {
            groupNameById.put(g.getId(), g.getName());
        }
        return groupNameById;
    }

    /** bkz. groupNameMap ile AYNI desen - "Hesap Eşleştirme Kuralları" Faz 2. */
    private Map<Long, String> accountCodeMap(Long companyId) {
        return accountMappingRuleService.cariAccountCodesByPartyId(companyId, PartyType.CUSTOMER);
    }

    /** bkz. GÖREV bölüm 1-2 - secilen grubun gercekten var, silinmemis ve CUSTOMER tipinde
     * oldugunu dogrular (API dogrudan cagrilabilecegi icin UI'daki dropdown'a guvenilmez -
     * FieldDefinitionValidationService'teki PARTY_GROUP:CUSTOMER sentinel'i ile AYNI kontrolun
     * ikinci, entity-seviyesindeki savunma katmani). */
    private Long resolveCustomerGroupId(Long companyId, Long requestedGroupId) {
        if (requestedGroupId == null) {
            return null;
        }
        PartyGroup group = partyGroupRepository
                .findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(requestedGroupId, companyId, PartyType.CUSTOMER)
                .orElseThrow(() -> new IllegalArgumentException("Seçilen Müşteri Grubu bulunamadı"));
        return group.getId();
    }

    /** bkz. PROGRESS madde 135 ([TC-SAT-081/082/087]) - VKN(10)/TCKN(11) checksum doğrulaması. */
    private static void assertValidTaxIdentity(String taxNumber) {
        if (taxNumber == null || taxNumber.isBlank()) {
            return;
        }
        String t = taxNumber.trim();
        if ((t.matches("\\d{10}") || t.matches("\\d{11}")) && !com.serp.service.TcknValidator.isValidTcknOrVkn(t)) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Geçersiz VKN/TCKN: " + t + " (sağlama/kontrol hanesi hatalı).");
        }
    }

    private static void applyCustomerExtras(Customer c, CustomerDto r) {
        c.setKepAddress(blank(r.getKepAddress()));
        if (r.getCommercialMessageConsent() != null) {
            c.setCommercialMessageConsent(r.getCommercialMessageConsent());
            c.setCommercialMessageConsentDate(Boolean.TRUE.equals(r.getCommercialMessageConsent()) ? r.getCommercialMessageConsentDate() : null);
        }
        c.setKvkkNoticeDate(r.getKvkkNoticeDate());
        c.setMersisNo(blank(r.getMersisNo()));
        c.setTradeRegistryNo(blank(r.getTradeRegistryNo()));
        c.setIsEarsivUser(Boolean.TRUE.equals(r.getIsEarsivUser()));
        c.setDefaultPriceListId(r.getDefaultPriceListId());
        c.setRegionCode(blank(r.getRegionCode()));
        c.setSalesChannel(blank(r.getSalesChannel()));
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(CustomerDto request, String resolvedCustomerCode) {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("company_name", request.getCompanyName() == null ? "" : request.getCompanyName());
        values.put("risk_limiti", request.getRiskLimit() == null ? "" : request.getRiskLimit());
        values.put("tax_number", request.getTaxNumber() == null ? "" : request.getTaxNumber());
        values.put("plasiyer_kodu", request.getSalesmanCode() == null ? "" : request.getSalesmanCode());
        values.put("tax_office", request.getTaxOffice() == null ? "" : request.getTaxOffice());
        values.put("email", request.getEmail() == null ? "" : request.getEmail());
        values.put("phone", request.getPhone() == null ? "" : request.getPhone());
        values.put("iban", request.getIban() == null ? "" : request.getIban());
        values.put("customer_code", resolvedCustomerCode == null ? "" : resolvedCustomerCode);
        values.put("currency", request.getCurrency() == null ? "" : request.getCurrency());
        values.put("payment_term_days", request.getPaymentTermDays() == null ? "" : request.getPaymentTermDays());
        values.put("customer_group_id", request.getCustomerGroupId() == null ? "" : request.getCustomerGroupId());
        values.put("special_code", request.getSpecialCode() == null ? "" : request.getSpecialCode());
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
                    // bkz. test.md MUH-05 - cariye özel hesap eşleştirmesi (varsa) artık yetim
                    // kalmasın.
                    accountMappingRuleService.deleteForParty(customer.getCompanyId(), com.serp.domain.common.PartyType.CUSTOMER, id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private CustomerDto toDto(
            Customer customer, PartyAddress defaultAddress, LocalDate lastTransactionDate,
            Map<Long, String> groupNameById, Map<Long, String> accountCodeById) {
        CustomerDto dto = new CustomerDto();
        dto.setId(customer.getId());
        dto.setCompanyId(customer.getCompanyId());
        dto.setCustomerCode(customer.getCustomerCode());
        dto.setCompanyName(customer.getCompanyName());
        dto.setTaxNumber(customer.getTaxNumber());
        dto.setTaxOffice(customer.getTaxOffice());
        dto.setTaxOfficeId(customer.getTaxOfficeId());
        dto.setEmail(customer.getEmail());
        dto.setPhone(customer.getPhone());
        dto.setIban(customer.getIban());
        dto.setIsEfaturaUser(customer.getIsEfaturaUser());
        dto.setRiskLimit(canSeeFinancials() ? customer.getRiskLimit() : null);
        dto.setMaxChequeTermDays(canSeeFinancials() ? customer.getMaxChequeTermDays() : null);
        dto.setSalesmanCode(customer.getSalesmanCode());
        dto.setBalance(canSeeFinancials() ? customer.getBalance() : null);
        dto.setCurrency(customer.getCurrency());
        dto.setCurrencyId(customer.getCurrencyId());
        dto.setPaymentTermDays(customer.getPaymentTermDays());
        dto.setCustomerGroupId(customer.getCustomerGroupId());
        dto.setCustomerGroupName(
                customer.getCustomerGroupId() == null ? null : groupNameById.get(customer.getCustomerGroupId()));
        dto.setAccountCode(accountCodeById.get(customer.getId()));
        dto.setSpecialCode(customer.getSpecialCode());
        dto.setKepAddress(customer.getKepAddress());
        dto.setCommercialMessageConsent(customer.getCommercialMessageConsent());
        dto.setCommercialMessageConsentDate(customer.getCommercialMessageConsentDate());
        dto.setKvkkNoticeDate(customer.getKvkkNoticeDate());
        dto.setMersisNo(customer.getMersisNo());
        dto.setTradeRegistryNo(customer.getTradeRegistryNo());
        dto.setIsEarsivUser(customer.getIsEarsivUser());
        dto.setDefaultPriceListId(customer.getDefaultPriceListId());
        dto.setRegionCode(customer.getRegionCode());
        dto.setSalesChannel(customer.getSalesChannel());
        dto.setIsActive(customer.getIsActive());
        dto.setRetailDefault(customer.getRetailDefault());
        // bkz. PROGRESS.md madde 37 - "Kullanilabilir Limit" = Kredi Limiti - Guncel Bakiye (hesaplanan, saklanmaz).
        BigDecimal riskLimit = customer.getRiskLimit() == null ? BigDecimal.ZERO : customer.getRiskLimit();
        BigDecimal balance = customer.getBalance() == null ? BigDecimal.ZERO : customer.getBalance();
        dto.setAvailableLimit(riskLimit.subtract(balance));
        dto.setLastTransactionDate(lastTransactionDate);
        if (defaultAddress != null) {
            dto.setDefaultCity(defaultAddress.getCity());
            dto.setDefaultDistrict(defaultAddress.getDistrict());
            dto.setDefaultCountry(defaultAddress.getCountry());
        }
        return dto;
    }

    private void resolveTaxOfficeTextFromId(CustomerDto request, Long companyId) {
        if (request.getTaxOfficeId() != null) {
            var item = masterDataLinkResolver.resolve(companyId, "TAX_OFFICE", request.getTaxOfficeId(), null);
            if (item != null) {
                request.setTaxOffice(com.serp.service.MasterDataLinkResolver.textOf(item));
            }
        }
    }

    private void applyTaxOffice(com.serp.domain.sales.Customer customer, Long companyId, Long taxOfficeId, String taxOffice) {
        var item = masterDataLinkResolver.resolve(companyId, "TAX_OFFICE", taxOfficeId, taxOffice);
        customer.setTaxOffice(item != null ? com.serp.service.MasterDataLinkResolver.textOf(item) : taxOffice);
        customer.setTaxOfficeId(item != null ? item.getId() : null);
    }

    private void resolveCurrencyTextFromId(CustomerDto request, Long companyId) {
        if (request.getCurrencyId() != null) {
            var item = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), null);
            if (item != null) {
                request.setCurrency(com.serp.service.MasterDataLinkResolver.textOf(item));
            }
        }
    }

    private static Integer positiveOrNull(Integer v) {
        return v == null || v <= 0 ? null : v;
    }
}
