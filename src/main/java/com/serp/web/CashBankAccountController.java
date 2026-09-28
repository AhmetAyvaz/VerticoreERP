package com.serp.web;

import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.InternalTransferRepository;
import com.serp.repository.PaymentRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DeletePolicyService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.CashBankAccountDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. serp-spec.md SS4.1 (Kasa/Banka Kart Tanimlama), SS0.1/SS1/SS4/SS13.
 *
 * <p>bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 1 - Hesap Tipi'ne (KASA/
 * BANKA/POS) gore hangi alanlarin ZORUNLU oldugu burada, backend katmaninda da TEKRAR
 * zorlanir (UI'da alani gizlemek tek basina yeterli degildir - bkz.
 * FieldDefinitionValidationService sinif yorumu, ayni ilke): Kasa -> yalnizca accountName/
 * currency/accountCode; Banka -> +bankName/iban; POS -> +linkedBankAccountId/
 * commissionRate/commissionVatRate/accountCode(POS TDHP)/commissionExpenseAccountCode/
 * commissionVatAccountCode.
 */
@RestController
@RequestMapping("/api/finance/accounts")
public class CashBankAccountController {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.serp.service.UserPermissionService userPermissionService;

    /** Referans okumalar (seçim kutuları) her role açık; bakiye/limit yalnızca ekran iznine sahip kullanıcıya gösterilir. */
    private boolean canSeeFinancials() {
        return userPermissionService == null || CurrentUser.get().role() == com.serp.domain.user.UserRole.ADMIN
                || userPermissionService.hasPermission(CurrentUser.get().userId(), "FINANCE.ACCOUNTS");
    }


    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    private static final String SCREEN_KEY = "finance.accounts.form";

    private final CashBankAccountRepository cashBankAccountRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final PaymentRepository paymentRepository;
    private final CheckNoteRepository checkNoteRepository;
    private final InternalTransferRepository internalTransferRepository;
    private final DeletePolicyService deletePolicyService;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public CashBankAccountController(
            CashBankAccountRepository cashBankAccountRepository,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            PaymentRepository paymentRepository,
            CheckNoteRepository checkNoteRepository,
            InternalTransferRepository internalTransferRepository,
            DeletePolicyService deletePolicyService,
            ChartOfAccountRepository chartOfAccountRepository) {
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.paymentRepository = paymentRepository;
        this.checkNoteRepository = checkNoteRepository;
        this.internalTransferRepository = internalTransferRepository;
        this.deletePolicyService = deletePolicyService;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    @GetMapping
    public List<CashBankAccountDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return cashBankAccountRepository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<CashBankAccountDto> get(@PathVariable Long id) {
        return cashBankAccountRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(a -> ResponseEntity.ok(toDto(a))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public CashBankAccountDto create(@RequestBody CashBankAccountDto request) {
        Long companyId = CurrentUser.get().companyId();
        AccountType accountType = validateAndResolveType(request);

        CashBankAccount account = new CashBankAccount();
        account.setCompanyId(companyId);
        account.setCurrentBalance(BigDecimal.ZERO);
        applyRequest(companyId, account, request, accountType);
        return toDto(cashBankAccountRepository.save(account));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CashBankAccountDto> update(@PathVariable Long id, @RequestBody CashBankAccountDto request) {
        Long companyId = CurrentUser.get().companyId();
        AccountType accountType = validateAndResolveType(request);
        return cashBankAccountRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .map(account -> {
                    applyRequest(companyId, account, request, accountType);
                    return ResponseEntity.ok(toDto(cashBankAccountRepository.save(account)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. AUDIT_REPORT.md v5 bulgu 1.2 - "Kasa/Banka Hesabı Silme Hiçbir Bakiye veya
     * İlişkili-Kayıt Kontrolü Yapmıyor": eskiden bu metot `Customer`/`Supplier`/`Product`/
     * `Warehouse` silme akışlarının HEPSİNDE kullanılan {@link DeletePolicyService} desenini
     * hiç kullanmıyordu - bakiyesi olan/onlarca Payment'ın referans ettiği bir hesap tek
     * tıkla, hiçbir uyarı olmadan "kayboluyordu" (soft-delete sonrası listede görünmüyordu).
     * Artık İKİ katmanlı korumalı: (1) sıfır olmayan bakiye HER ZAMAN (force ile bile)
     * engellenir - para "görünmez" olamaz; (2) bağlı Payment/CheckNote/InternalTransfer/POS
     * eşleştirmesi varsa `FIN_ACCOUNT_DELETE_WITH_HISTORY_ACTION` parametresi (BLOCK/
     * WARN_AND_ALLOW/ALLOW) uygulanır - diğer modüllerle TUTARLI. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean force) {
        return cashBankAccountRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .map(account -> {
                    if (account.getCurrentBalance() != null && account.getCurrentBalance().compareTo(BigDecimal.ZERO) != 0) {
                        throw new BusinessRuleViolationException(
                                "Bakiyesi sıfır olmayan bir Kasa/Banka/POS hesabı silinemez (mevcut bakiye: " + account.getCurrentBalance() + ").");
                    }
                    boolean hasRelatedRecords = paymentRepository.existsByCashBankAccountId(id)
                            || checkNoteRepository.existsByCashBankAccountId(id)
                            || internalTransferRepository.existsBySourceAccountIdOrTargetAccountId(id, id)
                            || cashBankAccountRepository.existsByLinkedBankAccountId(id);
                    deletePolicyService.checkDeletable(account.getCompanyId(), "FIN_ACCOUNT_DELETE_WITH_HISTORY_ACTION", hasRelatedRecords, force);
                    account.setIsDeleted(true);
                    cashBankAccountRepository.save(account);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. sinif yorumu - Hesap Tipi'ne gore dinamik zorunluluk. */
    private AccountType validateAndResolveType(CashBankAccountDto request) {
        Long companyId = CurrentUser.get().companyId();
        resolveCurrencyTextFromId(request, companyId);
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "account_name", request.getAccountName() == null ? "" : request.getAccountName(),
                        "account_type", request.getAccountType() == null ? "" : request.getAccountType(),
                        "currency", request.getCurrency() == null ? "" : request.getCurrency()));

        if (request.getAccountType() == null) {
            throw new BusinessRuleViolationException("Hesap Tipi seçilmelidir (Kasa/Banka/POS)");
        }
        AccountType accountType = AccountType.valueOf(request.getAccountType());

        if (accountType == AccountType.BANKA) {
            if (blank(request.getBankName()) || blank(request.getIban())) {
                throw new BusinessRuleViolationException("Banka için Banka Adi ve IBAN zorunludur");
            }
        } else if (accountType == AccountType.POS) {
            if (request.getLinkedBankAccountId() == null) {
                throw new BusinessRuleViolationException("POS için Bagli Banka seçilmelidir");
            }
            if (request.getCommissionRate() == null) {
                throw new BusinessRuleViolationException("POS için Komisyon Oranı (%) zorunludur");
            }
            if (request.getCommissionVatRate() == null) {
                throw new BusinessRuleViolationException("POS için Komisyon KDV Oranı (%) zorunludur");
            }
            if (blank(request.getAccountCode())) {
                throw new BusinessRuleViolationException("POS için POS TDHP Kodu zorunludur");
            }
            if (blank(request.getCommissionExpenseAccountCode())) {
                throw new BusinessRuleViolationException("POS için Komisyon Gider Kodu zorunludur");
            }
            if (blank(request.getCommissionVatAccountCode())) {
                throw new BusinessRuleViolationException("POS için Komisyon KDV Kodu zorunludur");
            }
        }
        return accountType;
    }

    private void applyRequest(Long companyId, CashBankAccount account, CashBankAccountDto request, AccountType accountType) {
        applyDefaultUsages(companyId, account, request.getDefaultUsages());
        account.setAccountName(request.getAccountName());
        account.setAccountType(accountType);
        var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
        account.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
        account.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
        requireValidAccountCodeIfPresent(companyId, request.getAccountCode());
        account.setAccountCode(request.getAccountCode());

        // bkz. sinif yorumu - Kasa'da Banka/POS alanlari ANLAMSIZ; girilmis olsa bile
        // KAYDEDILMEZ (tip degisince eski deger "hayalet" olarak kalmasin).
        if (accountType == AccountType.BANKA) {
            account.setBankName(request.getBankName());
            account.setBranchNo(request.getBranchNo());
            account.setAccountNo(request.getAccountNo());
            IbanCheck.require(request.getIban());
            account.setIban(request.getIban());
            account.setLinkedBankAccountId(null);
            account.setCommissionRate(null);
            account.setCommissionVatRate(null);
            account.setValorDays(null);
            account.setCommissionExpenseAccountCode(null);
            account.setCommissionVatAccountCode(null);
        } else if (accountType == AccountType.POS) {
            account.setLinkedBankAccountId(request.getLinkedBankAccountId());
            account.setCommissionRate(request.getCommissionRate());
            if (request.getCommissionVatRate() == null) {
                throw new BusinessRuleViolationException("POS hesabı için komisyon KDV oranı seçilmelidir.");
            }
            account.setCommissionVatRate(request.getCommissionVatRate());
            account.setValorDays(request.getValorDays());
            requireValidAccountCodeIfPresent(companyId, request.getCommissionExpenseAccountCode());
            requireValidAccountCodeIfPresent(companyId, request.getCommissionVatAccountCode());
            account.setCommissionExpenseAccountCode(request.getCommissionExpenseAccountCode());
            account.setCommissionVatAccountCode(request.getCommissionVatAccountCode());
            account.setBankName(null);
            account.setBranchNo(null);
            account.setAccountNo(null);
            account.setIban(null);
        } else {
            // KASA
            account.setBankName(null);
            account.setBranchNo(null);
            account.setAccountNo(null);
            account.setIban(null);
            account.setLinkedBankAccountId(null);
            account.setCommissionRate(null);
            account.setCommissionVatRate(null);
            account.setValorDays(null);
            account.setCommissionExpenseAccountCode(null);
            account.setCommissionVatAccountCode(null);
        }
    }

    /** Varsayılan kullanım işaretleri (null = değişiklik yok). Bir kullanım şirkette tek kartta durur: yeni karta verilince eski karttan kalkar. */
    private void applyDefaultUsages(Long companyId, CashBankAccount account, java.util.List<String> requested) {
        if (requested == null) {
            return;
        }
        java.util.Set<String> usages = new java.util.TreeSet<>();
        for (String u : requested) {
            try {
                usages.add(com.serp.service.CashBankAccountResolverService.Usage.valueOf(u).name());
            } catch (IllegalArgumentException | NullPointerException e) {
                throw new BusinessRuleViolationException("Geçersiz varsayılan kullanım: " + u);
            }
        }
        for (CashBankAccount other : cashBankAccountRepository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId)) {
            if (other.getId() != null && other.getId().equals(account.getId())) {
                continue;
            }
            java.util.Set<String> kept = new java.util.TreeSet<>(com.serp.service.CashBankAccountResolverService.usagesOf(other));
            if (kept.removeAll(usages)) {
                other.setDefaultUsages(String.join(",", kept));
                cashBankAccountRepository.save(other);
            }
        }
        account.setDefaultUsages(String.join(",", usages));
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** bkz. AccountMappingRuleService/VatRateAccountMappingService/SpecialTaxDefinitionService'teki
     * AYNI desen ("requireValidAccountCode") - alan burada MECBURİ kılınmıyor (Kasa/Banka için
     * hâlâ boş bırakılabilir), yalnızca DOLU girilmişse hesap planında GERÇEKTEN var olduğu
     * doğrulanır. Bunun eksikliği, hesap planında hiç karşılığı olmayan "CB-0001" gibi uydurma
     * kodların sessizce kaydedilip yevmiyeye kadar sızmasına yol açmıştı (canlı bulundu). */
    private void requireValidAccountCodeIfPresent(Long companyId, String code) {
        if (blank(code)) {
            return;
        }
        chartOfAccountRepository
                .findByCompanyIdAndAccountCode(companyId, code.trim())
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Geçersiz Hesap Kodu: " + code + " (Tek Düzen Hesap Planı'nda tanımlı değil)."));
    }

    private CashBankAccountDto toDto(CashBankAccount account) {
        CashBankAccountDto dto = new CashBankAccountDto();
        dto.setId(account.getId());
        dto.setCompanyId(account.getCompanyId());
        dto.setAccountName(account.getAccountName());
        dto.setAccountType(account.getAccountType() == null ? null : account.getAccountType().name());
        dto.setCurrency(account.getCurrency());
        dto.setCurrencyId(account.getCurrencyId());
        dto.setBankName(account.getBankName());
        dto.setBranchNo(account.getBranchNo());
        dto.setAccountNo(account.getAccountNo());
        dto.setIban(account.getIban());
        dto.setAccountCode(account.getAccountCode());
        dto.setCurrentBalance(canSeeFinancials() ? account.getCurrentBalance() : null);
        dto.setLinkedBankAccountId(account.getLinkedBankAccountId());
        if (account.getLinkedBankAccountId() != null) {
            cashBankAccountRepository.findById(account.getLinkedBankAccountId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).ifPresent(bank -> dto.setLinkedBankAccountName(bank.getAccountName()));
        }
        dto.setCommissionRate(account.getCommissionRate());
        dto.setCommissionVatRate(account.getCommissionVatRate());
        dto.setValorDays(account.getValorDays());
        dto.setCommissionExpenseAccountCode(account.getCommissionExpenseAccountCode());
        dto.setCommissionVatAccountCode(account.getCommissionVatAccountCode());
        dto.setDefaultUsages(new java.util.ArrayList<>(new java.util.TreeSet<>(com.serp.service.CashBankAccountResolverService.usagesOf(account))));
        return dto;
    }

    private void resolveCurrencyTextFromId(CashBankAccountDto request, Long companyId) {
        if (request.getCurrencyId() != null) {
            var item = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), null);
            if (item != null) {
                request.setCurrency(com.serp.service.MasterDataLinkResolver.textOf(item));
            }
        }
    }
}
